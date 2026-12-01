package com.dementiahelper.directory;

import com.dementiahelper.api.ApiException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The directory's public service: what other modules (review, ingest) and the directory's own controllers use
 * to read and change listings. No access checks here: the routes decide who may call what (SecurityConfig), and
 * review decides what goes live.
 */
@Service
public class Directory {

    /** Codes the web app can branch on. */
    public enum Error { NOT_FOUND, INVALID, VERSION_CONFLICT, RETIRED, NOT_SHOWN, UNKNOWN_SOURCE }

    /** Listings an admin or reviewer types in. */
    public static final String HAND_SOURCE = "hand";

    private final JdbcClient jdbc;
    private final Validator validator;
    private final String defaultMarket;

    Directory(JdbcClient jdbc, Validator validator, @Value("${dementiahelper.default-market}") String defaultMarket) {
        this.jdbc = jdbc;
        this.validator = validator;
        this.defaultMarket = defaultMarket;
    }

    /** Every category, in the order families see them. */
    @Transactional(readOnly = true)
    public List<Category> categories() {
        return jdbc.sql("select code, label from category order by sort_order")
                .query((rs, n) -> new Category(rs.getString("code"), rs.getString("label"))).list();
    }

    /**
     * A category families can find something in.
     *
     * @param local    listings shown in the default market
     * @param national listings shown anywhere (no market)
     */
    public record CategoryCount(String code, String label, int local, int national) {
    }

    /**
     * Categories with at least one listing families can see (live, or stale: stale ones are still shown, marked as
     * maybe out of date) in the default market or nationally, in the order families see them. Empty ones are left
     * out so nobody lands on an empty section.
     */
    @Transactional(readOnly = true)
    public List<CategoryCount> categoryCounts() {
        return jdbc.sql("""
                        select c.code, c.label,
                          count(distinct r.id) filter (where r.market = :market) as local,
                          count(distinct r.id) filter (where r.market is null) as national
                        from category c
                        join resource_category rc on rc.category = c.code
                        join resource r on r.id = rc.resource_id
                        where r.status in ('LIVE', 'STALE') and (r.market = :market or r.market is null)
                        group by c.code, c.label, c.sort_order
                        order by c.sort_order
                        """)
                .param("market", defaultMarket)
                .query((rs, n) -> new CategoryCount(rs.getString("code"), rs.getString("label"), rs.getInt("local"),
                        rs.getInt("national")))
                .list();
    }

    Map<String, String> categoryLabels() {
        Map<String, String> labels = new LinkedHashMap<>();
        categories().forEach(c -> labels.put(c.code(), c.label()));
        return labels;
    }

    /**
     * Checks a listing and puts it in its stored form: trimmed, blanks as null, lists in a fixed order, the pilot
     * market filled in for a place-bound listing. Throws 400 ({@link Error#INVALID}) with what's wrong.
     */
    @Transactional(readOnly = true)
    public ResourceInput validate(ResourceInput input) {
        if (input == null) {
            throw invalid("The listing is missing");
        }
        Set<ConstraintViolation<ResourceInput>> violations = validator.validate(input);
        if (!violations.isEmpty()) {
            throw invalid(violations.stream()
                    .map(v -> v.getPropertyPath() + " " + v.getMessage())
                    .sorted()
                    .collect(Collectors.joining("; ")));
        }
        Map<String, String> labels = categoryLabels();
        List<String> order = List.copyOf(labels.keySet());
        List<String> categories = input.categories().stream().map(String::trim).distinct().toList();
        List<String> unknown = categories.stream().filter(c -> !labels.containsKey(c)).toList();
        if (!unknown.isEmpty()) {
            throw invalid("categories: unknown " + String.join(", ", unknown));
        }
        categories = categories.stream().sorted(Comparator.comparingInt(order::indexOf)).toList();

        List<DementiaType> types = input.dementiaTypes() == null || input.dementiaTypes().isEmpty()
                ? List.of(DementiaType.ALL)
                : List.copyOf(new TreeSet<>(input.dementiaTypes()));
        if (types.contains(DementiaType.ALL) && types.size() > 1) {
            throw invalid("dementiaTypes: ALL is for general resources and can't be combined with a specific type");
        }
        List<Format> formats = List.copyOf(new TreeSet<>(input.formats()));

        String market = blankToNull(input.market());
        String county = blankToNull(input.county());
        if (market == null && (formats.contains(Format.IN_PERSON) || county != null || input.location() != null)) {
            market = defaultMarket;
        }
        return new ResourceInput(input.type(), input.name().trim(), blankToNull(input.summary()), categories, types, formats,
                market, county, input.location(), blankToNull(input.addressLine()), blankToNull(input.city()),
                blankToNull(input.region()), blankToNull(input.postalCode()), blankToNull(input.phone()),
                blankToNull(input.website()), blankToNull(input.email()), blankToNull(input.hours()),
                blankToNull(input.sourceUrl()), input.ownership(), blankToNull(input.disclosure()));
    }

    /**
     * Adds a listing that a person has checked, so it goes live at once with them as its verifier: an admin's hand
     * entry, or a proposed new listing a reviewer approved. 409 if the source already has a listing with that id.
     */
    @Transactional
    public ResourceView createLive(String source, String sourceId, ResourceInput input, UUID verifiedBy) {
        return insertLive(source, sourceId, input, verifiedBy, Instant.now());
    }

    /**
     * As above, for a proposal whose proposer recorded when they checked it against the source (the seed list): that
     * check is the listing's last-verified date, so its freshness window counts from then. Never later than now.
     */
    @Transactional
    public ResourceView createLive(String source, String sourceId, ResourceInput input, UUID verifiedBy, Instant verifiedAt) {
        Instant now = Instant.now();
        return insertLive(source, sourceId, input, verifiedBy, verifiedAt == null || verifiedAt.isAfter(now) ? now : verifiedAt);
    }

    /**
     * Adds a listing from an official source's sync (ingest): live at once, verified as of the sync, with no person as
     * verifier. Only for sources whose data may go live after validation ({@code source.auto_publish}).
     */
    @Transactional
    public ResourceView createFromSync(String source, String sourceId, ResourceInput input, Instant syncedAt) {
        requireAutoPublish(source);
        return insertLive(source, sourceId, input, null, syncedAt);
    }

    private ResourceView insertLive(String source, String sourceId, ResourceInput input, UUID verifiedBy, Instant at) {
        ResourceInput r = validate(input);
        requireSource(source);
        UUID id = UUID.randomUUID();
        Timestamp now = Timestamp.from(at);
        jdbc.sql("""
                        insert into resource (id, source, source_id, type, name, summary, dementia_types, formats, market,
                          county, location, address_line, city, region, postal_code, phone, website, email, hours,
                          source_url, ownership, disclosure, status, last_verified_at, last_verified_by, created_at,
                          updated_at, version)
                        values (:id, :source, :sourceId, :type, :name, :summary, cast(:dementiaTypes as text[]),
                          cast(:formats as text[]), :market, :county, """ + POINT + """
                        , :addressLine, :city, :region, :postalCode, :phone, :website, :email, :hours, :sourceUrl,
                          :ownership, :disclosure, 'LIVE', :now, :verifiedBy, :now, :now, 0)
                        """)
                .paramSource(params(r)
                        .addValue("id", id)
                        .addValue("source", source)
                        .addValue("sourceId", sourceId)
                        .addValue("now", now)
                        .addValue("verifiedBy", verifiedBy, Types.OTHER))
                .update();
        writeCategories(id, r.categories());
        return get(id);
    }

    /**
     * Replaces a listing's details, if nobody changed it since {@code expectedVersion}. With {@code verified}, the
     * person saving it has also checked it is right: last-verified moves to now and a stale listing is live again.
     */
    @Transactional
    public ResourceView update(UUID id, long expectedVersion, ResourceInput input, boolean verified, UUID by) {
        ResourceInput r = validate(input);
        int updated = jdbc.sql("""
                        update resource set type = :type, name = :name, summary = :summary,
                          dementia_types = cast(:dementiaTypes as text[]), formats = cast(:formats as text[]),
                          market = :market, county = :county, location = """ + POINT + """
                        , address_line = :addressLine, city = :city, region = :region, postal_code = :postalCode,
                          phone = :phone, website = :website, email = :email, hours = :hours, source_url = :sourceUrl,
                          ownership = :ownership, disclosure = :disclosure, version = version + 1, updated_at = :now,
                          last_verified_at = case when :verified then :now else last_verified_at end,
                          last_verified_by = case when :verified then :by else last_verified_by end,
                          status = case when :verified and status = 'STALE' then 'LIVE' else status end
                        where id = :id and version = :version and status <> 'RETIRED'
                        """)
                .paramSource(params(r)
                        .addValue("id", id)
                        .addValue("version", expectedVersion)
                        .addValue("now", Timestamp.from(Instant.now()))
                        .addValue("verified", verified)
                        .addValue("by", by, Types.OTHER))
                .update();
        if (updated == 0) {
            throw whyNotWritten(id);
        }
        writeCategories(id, r.categories());
        return get(id);
    }

    /** Takes a listing down for good. {@code expectedVersion} null skips the version check. */
    @Transactional
    public ResourceView retire(UUID id, Long expectedVersion) {
        int updated = jdbc.sql("""
                        update resource set status = 'RETIRED', version = version + 1, updated_at = now()
                        where id = :id and status <> 'RETIRED' and (:anyVersion or version = :version)
                        """)
                .param("id", id)
                .param("anyVersion", expectedVersion == null)
                .param("version", expectedVersion == null ? -1L : expectedVersion)
                .update();
        if (updated == 0) {
            throw whyNotWritten(id);
        }
        return get(id);
    }

    /** Someone checked a live or stale listing is still right: last-verified moves to now and it is live again. */
    @Transactional
    public ResourceView verify(UUID id, UUID by) {
        int updated = jdbc.sql("""
                        update resource set status = 'LIVE', last_verified_at = now(), last_verified_by = :by, updated_at = now()
                        where id = :id and status in ('LIVE', 'STALE')
                        """)
                .param("id", id)
                .param("by", by, Types.OTHER)
                .update();
        if (updated == 0) {
            ResourceView current = get(id);
            throw new ApiException(HttpStatus.CONFLICT, Error.NOT_SHOWN,
                    "Only live or stale listings can be re-verified; this one is " + current.status());
        }
        return get(id);
    }

    /**
     * Marks live listings of a type that were last verified before {@code verifiedBefore} as stale: still shown, with
     * a "may be out of date" note, and waiting to be re-verified. Returns how many. Leaves {@code version} alone, so an
     * edit someone has open still saves.
     */
    @Transactional
    public int markStale(ResourceType type, Instant verifiedBefore) {
        return jdbc.sql("""
                        update resource set status = 'STALE', updated_at = now()
                        where status = 'LIVE' and type = :type and last_verified_at < :before
                        """)
                .param("type", type.name())
                .param("before", Timestamp.from(verifiedBefore))
                .update();
    }

    /**
     * Applies an official source's sync to one of its listings (ingest): the source's details replace the listing's,
     * verified as of the sync, and a stale listing is live again. No version check: the source is the authority for
     * its own records, and changes it may not make on its own go through review instead. Refuses a retired listing.
     */
    @Transactional
    public ResourceView applySync(UUID id, ResourceInput input, Instant syncedAt) {
        ResourceInput r = validate(input);
        ResourceView current = get(id);
        requireAutoPublish(current.source());
        int updated = jdbc.sql("""
                        update resource set type = :type, name = :name, summary = :summary,
                          dementia_types = cast(:dementiaTypes as text[]), formats = cast(:formats as text[]),
                          market = :market, county = :county, location = """ + POINT + """
                        , address_line = :addressLine, city = :city, region = :region, postal_code = :postalCode,
                          phone = :phone, website = :website, email = :email, hours = :hours, source_url = :sourceUrl,
                          ownership = :ownership, disclosure = :disclosure, version = version + 1, updated_at = now(),
                          last_verified_at = :syncedAt, last_verified_by = null, status = 'LIVE'
                        where id = :id and status <> 'RETIRED'
                        """)
                .paramSource(params(r)
                        .addValue("id", id)
                        .addValue("syncedAt", Timestamp.from(syncedAt)))
                .update();
        if (updated == 0) {
            throw whyNotWritten(id);
        }
        writeCategories(id, r.categories());
        return get(id);
    }

    /**
     * A source's sync found these records unchanged: their listings count as verified as of the sync, and stale ones
     * are live again. Leaves {@code version} alone. Returns how many listings it touched.
     */
    @Transactional
    public int confirmSync(String source, Collection<String> sourceIds, Instant syncedAt) {
        if (sourceIds.isEmpty()) {
            return 0;
        }
        return jdbc.sql("""
                        update resource set last_verified_at = :syncedAt, status = 'LIVE', updated_at = now()
                        where source = :source and source_id = any (cast(:ids as text[])) and status in ('LIVE', 'STALE')
                        """)
                .param("syncedAt", Timestamp.from(syncedAt))
                .param("source", source)
                .param("ids", sourceIds.toArray(String[]::new))
                .update();
    }

    /**
     * Marks a source's live listings last verified before {@code verifiedBefore} as stale: the source's sync failed,
     * or hasn't succeeded within its schedule (ingest). Leaves {@code version} alone. Returns how many.
     */
    @Transactional
    public int markSourceStale(String source, Instant verifiedBefore) {
        return jdbc.sql("""
                        update resource set status = 'STALE', updated_at = now()
                        where status = 'LIVE' and source = :source and last_verified_at < :before
                        """)
                .param("source", source)
                .param("before", Timestamp.from(verifiedBefore))
                .update();
    }

    /** Every listing from a source, in any status, for a sync to compare against. */
    @Transactional(readOnly = true)
    public List<ResourceView> fromSource(String source) {
        return jdbc.sql(ResourceRows.SELECT + " where r.source = :source order by r.source_id")
                .param("source", source)
                .query((rs, n) -> ResourceRows.view(rs)).list();
    }

    /**
     * Where a ZIP code is, by its Census ZCTA point (V7): its county and state, for placing a provider whose source
     * gives only an address.
     */
    public record PostalPlace(String code, String county, String region, ResourceInput.Point location) {
    }

    /** Every ZIP code the directory knows, by code. */
    @Transactional(readOnly = true)
    public Map<String, PostalPlace> postalPlaces() {
        Map<String, PostalPlace> places = new HashMap<>();
        jdbc.sql("""
                        select code, county, region, ST_Y(location::geometry) as latitude,
                          ST_X(location::geometry) as longitude
                        from postal_code
                        """)
                .query(rs -> {
                    String code = rs.getString("code");
                    places.put(code, new PostalPlace(code, rs.getString("county"), rs.getString("region"),
                            new ResourceInput.Point(rs.getDouble("latitude"), rs.getDouble("longitude"))));
                });
        return places;
    }

    @Transactional(readOnly = true)
    public Optional<ResourceView> find(UUID id) {
        return jdbc.sql(ResourceRows.SELECT + " where r.id = :id").param("id", id).query((rs, n) -> ResourceRows.view(rs)).optional();
    }

    /** 404 ({@link Error#NOT_FOUND}) when there's no such listing. */
    @Transactional(readOnly = true)
    public ResourceView get(UUID id) {
        return find(id).orElseThrow(() -> notFound());
    }

    /** Listing names by id, in one query, for queues that show many listings. Unknown ids are left out. */
    @Transactional(readOnly = true)
    public Map<UUID, String> names(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> names = new HashMap<>();
        jdbc.sql("select id, name from resource where id = any (cast(:ids as uuid[]))")
                .param("ids", ids.stream().map(UUID::toString).toArray(String[]::new))
                .query(rs -> {
                    names.put(rs.getObject("id", UUID.class), rs.getString("name"));
                });
        return names;
    }

    /** Whether a listing (in any status) already came from this source record. */
    @Transactional(readOnly = true)
    public boolean hasListing(String source, String sourceId) {
        return jdbc.sql("select count(*) from resource where source = :source and source_id = :sourceId")
                .param("source", source).param("sourceId", sourceId).query(Integer.class).single() > 0;
    }

    /** Whether families can see the listing (live or stale). */
    @Transactional(readOnly = true)
    public boolean isShown(UUID id) {
        return find(id).map(v -> v.status().shown()).orElse(false);
    }

    /**
     * Listings for admins and reviewers, any status or one. A stale list comes oldest-verified first, as the
     * re-verify queue; anything else by name.
     */
    @Transactional(readOnly = true)
    public List<ResourceView> list(ResourceStatus status, String nameContains, int limit) {
        List<String> where = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();
        if (status != null) {
            where.add("r.status = :status");
            params.put("status", status.name());
        }
        if (nameContains != null && !nameContains.isBlank()) {
            where.add("r.name ilike :name escape '\\'");
            params.put("name", "%" + likeEscape(nameContains.trim()) + "%");
        }
        String order = status == ResourceStatus.STALE ? "r.last_verified_at asc, r.name" : "lower(r.name), r.id";
        String sql = ResourceRows.SELECT + (where.isEmpty() ? "" : " where " + String.join(" and ", where))
                + " order by " + order + " limit :limit";
        params.put("limit", Math.clamp(limit, 1, 500));
        return jdbc.sql(sql).params(params).query((rs, n) -> ResourceRows.view(rs)).list();
    }

    /** A listing families can see, or 404. */
    @Transactional(readOnly = true)
    public Listing listing(UUID id) {
        ResourceView v = find(id).filter(r -> r.status().shown()).orElseThrow(Directory::notFound);
        return ResourceRows.listing(v, categoryLabels(), null);
    }

    static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, Error.NOT_FOUND, "We couldn't find that listing.");
    }

    static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, Error.INVALID, message);
    }

    /** The location as a geography point, or null; reads :latitude and :longitude, or :hasLocation false. */
    private static final String POINT =
            "case when :hasLocation then ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography end";

    private static Map<String, Object> paramsMap(ResourceInput r) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("type", r.type().name());
        p.put("name", r.name());
        p.put("summary", r.summary());
        p.put("dementiaTypes", r.dementiaTypes().stream().map(Enum::name).toArray(String[]::new));
        p.put("formats", r.formats().stream().map(Enum::name).toArray(String[]::new));
        p.put("market", r.market());
        p.put("county", r.county());
        p.put("hasLocation", r.location() != null);
        p.put("latitude", r.location() == null ? 0.0 : r.location().latitude());
        p.put("longitude", r.location() == null ? 0.0 : r.location().longitude());
        p.put("addressLine", r.addressLine());
        p.put("city", r.city());
        p.put("region", r.region());
        p.put("postalCode", r.postalCode());
        p.put("phone", r.phone());
        p.put("website", r.website());
        p.put("email", r.email());
        p.put("hours", r.hours());
        p.put("sourceUrl", r.sourceUrl());
        p.put("ownership", r.ownership() == null ? null : r.ownership().name());
        p.put("disclosure", r.disclosure());
        return p;
    }

    private static MapSqlParameterSource params(ResourceInput r) {
        var source = new MapSqlParameterSource();
        // Typed nulls: Postgres can't always infer the type of a bare null parameter.
        paramsMap(r).forEach((k, v) -> {
            if (v == null) {
                source.addValue(k, null, Types.VARCHAR);
            } else {
                source.addValue(k, v);
            }
        });
        return source;
    }

    private void writeCategories(UUID id, List<String> categories) {
        jdbc.sql("delete from resource_category where resource_id = :id").param("id", id).update();
        for (String c : categories) {
            jdbc.sql("insert into resource_category (resource_id, category) values (:id, :category)")
                    .param("id", id).param("category", c).update();
        }
    }

    private void requireSource(String source) {
        boolean exists = jdbc.sql("select count(*) from source where code = :code").param("code", source)
                .query(Integer.class).single() > 0;
        if (!exists) {
            throw new ApiException(HttpStatus.BAD_REQUEST, Error.UNKNOWN_SOURCE, "There is no source called " + source);
        }
    }

    private void requireAutoPublish(String source) {
        boolean autoPublish = jdbc.sql("select auto_publish from source where code = :code").param("code", source)
                .query(Boolean.class).optional().orElse(false);
        if (!autoPublish) {
            throw new IllegalStateException("Source " + source + " may not publish without review");
        }
    }

    private ApiException whyNotWritten(UUID id) {
        ResourceView current = get(id);
        if (current.status() == ResourceStatus.RETIRED) {
            return new ApiException(HttpStatus.CONFLICT, Error.RETIRED, "This listing was retired and can't be changed.");
        }
        return new ApiException(HttpStatus.CONFLICT, Error.VERSION_CONFLICT,
                "Someone changed this listing while you were working on it. Reload it and try again.");
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    static String likeEscape(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
