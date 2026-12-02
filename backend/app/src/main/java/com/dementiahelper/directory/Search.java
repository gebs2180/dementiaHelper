package com.dementiahelper.directory;

import com.dementiahelper.api.ApiException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public search: live and stale listings only, by need, dementia type, format and place. A place-bound listing
 * belongs to a market and, optionally, a county; national phone and online listings have no market and always come
 * back in their own list. The place searched from (a ZIP code or the browser's location) is used for this one query:
 * it is never stored or logged.
 */
@Component
class Search {

    enum Error { UNKNOWN_POSTAL_CODE, INVALID }

    static final double METERS_PER_MILE = 1609.344;
    static final double DEFAULT_RADIUS_MILES = 25;
    static final double MAX_RADIUS_MILES = 100;
    static final int DEFAULT_LIMIT = 50;
    static final int MAX_LIMIT = 100;
    static final int MAX_QUERY_LENGTH = 100;
    static final int MAX_QUERY_WORDS = 8;
    /** What a name search matches: the name and summary, lower case, without apostrophes. Same as the V8 index. */
    static final String SEARCH_TEXT = "lower(translate(r.name || ' ' || coalesce(r.summary, ''), '''’', ''))";

    /**
     * @param categories   category codes: listings in any of them; empty for all
     * @param q            words to find in the name or summary, any case, parts of words too ("pro sen"). Used for
     *                     this one query: never stored or logged
     * @param dementiaType listings for this type, and general ones (ALL). The ones tagged for this type come first,
     *                     so a family looking for Lewy body help sees it before the general list
     * @param postalCode   a five-digit ZIP code to measure distance from
     * @param latitude     with longitude, a place to measure distance from instead of a ZIP code
     * @param radiusMiles  how far from the place to look; default 25, at most 100
     * @param market       the market to search; the pilot market by default
     * @param limit        how many local listings to return; default 50, at most 100
     * @param offset       how many local listings to skip, for the next page
     */
    record Query(List<String> categories, String q, DementiaType dementiaType, ResourceType type, Format format,
                 String postalCode, String county, Double latitude, Double longitude, Double radiusMiles, String market,
                 Integer limit, Integer offset) {
    }

    /**
     * @param local    listings in the market: nearest first when searching from a place, otherwise by name. Ones
     *                 with no location (a local phone program, say) come last
     * @param localTotal how many local listings match in all, for "12 near 43215" and the page numbers
     * @param localForType how many of those are tagged for the dementia type searched for; they come first. 0 without
     *                 a type
     * @param national phone and online listings for anyone, by name (at most 100); with a dementia type, the ones
     *                 tagged for it first
     * @param highlights "Good places to start" (Zach, 2026-12-02): on the first page of a search by category, up to 3
     *                 listings an admin chose for those categories, in the admin's order, each with its reason. Only
     *                 live ones (not stale) that fit every other filter here, so a family in one county is never shown
     *                 a group in another. They also appear in local or national in their usual place. Empty otherwise
     */
    record Result(List<Listing> local, int localTotal, int localForType, List<Listing> national,
                  List<Highlight> highlights) {
    }

    /** A good place to start, and the reason an admin gave, which families see. */
    record Highlight(String reason, Listing listing) {
    }

    private record Origin(double latitude, double longitude) {
    }

    private final JdbcClient jdbc;
    private final Directory directory;
    private final String defaultMarket;

    Search(JdbcClient jdbc, Directory directory, @Value("${dementiahelper.default-market}") String defaultMarket) {
        this.jdbc = jdbc;
        this.directory = directory;
        this.defaultMarket = defaultMarket;
    }

    @Transactional(readOnly = true)
    Result search(Query q) {
        Map<String, String> labels = directory.categoryLabels();
        List<String> categories = q.categories() == null ? List.of()
                : q.categories().stream().filter(c -> c != null && !c.isBlank()).map(String::trim).distinct().toList();
        for (String c : categories) {
            if (!labels.containsKey(c)) {
                throw invalid("There is no category called " + c);
            }
        }
        List<String> words = words(q.q());
        Origin origin = origin(q);
        double radius = q.radiusMiles() == null ? DEFAULT_RADIUS_MILES : q.radiusMiles();
        if (!(radius > 0 && radius <= MAX_RADIUS_MILES)) {
            throw invalid("radiusMiles must be more than 0 and at most " + (int) MAX_RADIUS_MILES);
        }
        int limit = q.limit() == null ? DEFAULT_LIMIT : q.limit();
        if (limit < 1 || limit > MAX_LIMIT) {
            throw invalid("limit must be between 1 and " + MAX_LIMIT);
        }
        int offset = q.offset() == null ? 0 : q.offset();
        if (offset < 0 || offset > 10_000) {
            throw invalid("offset must be between 0 and 10000");
        }

        List<String> where = new ArrayList<>(List.of("r.status in ('LIVE', 'STALE')"));
        Map<String, Object> params = new LinkedHashMap<>();
        if (!categories.isEmpty()) {
            where.add("exists (select 1 from resource_category rc where rc.resource_id = r.id"
                    + " and rc.category = any (cast(:categories as text[])))");
            params.put("categories", categories.toArray(String[]::new));
        }
        for (int i = 0; i < words.size(); i++) {
            where.add(SEARCH_TEXT + " like :word" + i + " escape '\\'");
            params.put("word" + i, "%" + Directory.likeEscape(words.get(i)) + "%");
        }
        boolean byType = q.dementiaType() != null && q.dementiaType() != DementiaType.ALL;
        // Listings tagged for the type come before the general ones (Zach, 2026-11-30): nearly everything is general,
        // so without this the list looks the same whichever type is chosen.
        String typeFirst = "";
        if (byType) {
            // General resources show for every type (CLAUDE.md, decisions).
            where.add("r.dementia_types && cast(:dementiaTypes as text[])");
            params.put("dementiaTypes", new String[] {DementiaType.ALL.name(), q.dementiaType().name()});
            params.put("dementiaType", q.dementiaType().name());
            typeFirst = "(:dementiaType <> all (r.dementia_types)), ";
        }
        if (q.type() != null) {
            where.add("r.type = :type");
            params.put("type", q.type().name());
        }
        if (q.format() != null) {
            where.add(":format = any (r.formats)");
            params.put("format", q.format().name());
        }

        List<String> nationalWhere = new ArrayList<>(where);
        nationalWhere.add("r.market is null");
        List<Listing> national = jdbc.sql(ResourceRows.SELECT + " where " + String.join(" and ", nationalWhere)
                        + " order by " + typeFirst + "lower(r.name), r.id limit :limit")
                .params(params).param("limit", MAX_LIMIT)
                .query((rs, n) -> ResourceRows.listing(ResourceRows.view(rs), labels, null)).list();

        // What makes a listing local to this search: the market, and the county or distance if given.
        List<String> localOnly = new ArrayList<>();
        Map<String, Object> localParams = new LinkedHashMap<>(params);
        localOnly.add("r.market = :market");
        localParams.put("market", q.market() == null || q.market().isBlank() ? defaultMarket : q.market().trim());
        if (q.county() != null && !q.county().isBlank()) {
            localOnly.add("lower(r.county) = lower(:county)");
            localParams.put("county", q.county().trim());
        }
        String select = ResourceRows.SELECT;
        String order = "lower(r.name), r.id";
        if (origin != null) {
            String point = "ST_SetSRID(ST_MakePoint(:originLongitude, :originLatitude), 4326)::geography";
            select = select.replaceFirst("select ", "select ST_Distance(r.location, " + point + ") / " + METERS_PER_MILE
                    + " as distance_miles, ");
            localOnly.add("(r.location is null or ST_DWithin(r.location, " + point + ", :meters))");
            localParams.put("originLatitude", origin.latitude());
            localParams.put("originLongitude", origin.longitude());
            localParams.put("meters", radius * METERS_PER_MILE);
            order = "distance_miles nulls last, lower(r.name), r.id";
        }
        List<String> localWhere = new ArrayList<>(where);
        localWhere.addAll(localOnly);
        boolean withDistance = origin != null;
        String forType = byType ? "count(*) filter (where :dementiaType = any (r.dementia_types))" : "0";
        int[] totals = jdbc.sql("select count(*) as total, " + forType + " as for_type from resource r where "
                        + String.join(" and ", localWhere))
                .params(localParams).query((rs, n) -> new int[] {rs.getInt("total"), rs.getInt("for_type")}).single();
        List<Listing> local = jdbc.sql(select + " where " + String.join(" and ", localWhere) + " order by " + typeFirst + order
                        + " limit :limit offset :offset")
                .params(localParams).param("limit", limit).param("offset", offset)
                .query((rs, n) -> ResourceRows.listing(ResourceRows.view(rs), labels, miles(rs, withDistance))).list();

        List<Highlight> highlights = List.of();
        if (!categories.isEmpty() && offset == 0) {
            // Same filters as the lists, but live only (a stale listing isn't a good place to start), and either
            // national or local to this search.
            List<String> highlightWhere = new ArrayList<>(where);
            highlightWhere.add("r.status = 'LIVE'");
            // Still in the category it was highlighted for: an edit may have taken it out.
            highlightWhere.add("exists (select 1 from resource_category hrc where hrc.resource_id = r.id"
                    + " and hrc.category = h.category)");
            highlightWhere.add("(r.market is null or (" + String.join(" and ", localOnly) + "))");
            highlights = jdbc.sql(select.replaceFirst("select ", "select h.reason as highlight_reason, ")
                            + " join category_highlight h on h.resource_id = r.id and h.category = any (cast(:categories as text[]))"
                            + " join category hc on hc.code = h.category"
                            + " where " + String.join(" and ", highlightWhere)
                            + " order by hc.sort_order, h.position")
                    .params(localParams)
                    .query((rs, n) -> new Highlight(rs.getString("highlight_reason"),
                            ResourceRows.listing(ResourceRows.view(rs), labels, miles(rs, withDistance))))
                    .list();
            // A listing highlighted in two of the categories shows once; a topic of two categories still shows 3 at most.
            Set<UUID> seen = new HashSet<>();
            highlights = highlights.stream().filter(h -> seen.add(h.listing().id())).limit(Highlights.MAX).toList();
        }
        return new Result(local, totals[0], totals[1], national, highlights);
    }

    private static Double miles(ResultSet rs, boolean withDistance) throws SQLException {
        if (!withDistance) {
            return null;
        }
        double d = rs.getDouble("distance_miles");
        return rs.wasNull() ? null : Math.round(d * 10) / 10.0;
    }

    /**
     * The words of a name search, lower case, apostrophes dropped ("Alzheimer's" finds "Alzheimers"). Empty for no
     * search. 400 if it is too long, so nobody can send a huge pattern.
     */
    static List<String> words(String q) {
        if (q == null || q.isBlank()) {
            return List.of();
        }
        if (q.length() > MAX_QUERY_LENGTH) {
            throw invalid("Search by name takes at most " + MAX_QUERY_LENGTH + " letters");
        }
        List<String> words = java.util.Arrays.stream(q.toLowerCase(java.util.Locale.ROOT).replace("'", "").replace("’", "")
                        .split("[\\s,;:.()\"]+"))
                .filter(w -> !w.isBlank()).distinct().toList();
        if (words.size() > MAX_QUERY_WORDS) {
            throw invalid("Search by name takes at most " + MAX_QUERY_WORDS + " words");
        }
        return words;
    }

    private Origin origin(Query q) {
        boolean hasPostal = q.postalCode() != null && !q.postalCode().isBlank();
        boolean hasPoint = q.latitude() != null || q.longitude() != null;
        if (hasPostal && hasPoint) {
            throw invalid("Search from a ZIP code or a location, not both");
        }
        if (hasPoint) {
            if (q.latitude() == null || q.longitude() == null
                    || Math.abs(q.latitude()) > 90 || Math.abs(q.longitude()) > 180) {
                throw invalid("latitude and longitude go together: latitude -90 to 90, longitude -180 to 180");
            }
            return new Origin(q.latitude(), q.longitude());
        }
        if (!hasPostal) {
            return null;
        }
        String zip = q.postalCode().trim();
        if (!zip.matches("^[0-9]{5}$")) {
            throw invalid("A ZIP code is five digits");
        }
        return jdbc.sql("select ST_Y(location::geometry) as latitude, ST_X(location::geometry) as longitude from postal_code where code = :code")
                .param("code", zip)
                .query((rs, n) -> new Origin(rs.getDouble("latitude"), rs.getDouble("longitude")))
                .optional()
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, Error.UNKNOWN_POSTAL_CODE,
                        "We don't know that ZIP code yet. Try searching by county instead."));
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, Error.INVALID, message);
    }
}
