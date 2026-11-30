package com.dementiahelper.directory;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/** How a resource row is read: the one SELECT the directory uses, and its mapping. */
final class ResourceRows {

    /** Columns of a resource with its source name and categories (in the category list's order). */
    static final String SELECT = """
            select r.id, r.source, s.name as source_name, r.source_id, r.type, r.name, r.summary, r.dementia_types,
              r.formats, r.market, r.county, ST_Y(r.location::geometry) as latitude, ST_X(r.location::geometry) as longitude,
              r.address_line, r.city, r.region, r.postal_code, r.phone, r.website, r.email, r.hours, r.source_url,
              r.ownership, r.disclosure, r.status, r.version, r.last_verified_at, r.last_verified_by, r.created_at,
              r.updated_at,
              array(select rc.category from resource_category rc join category c on c.code = rc.category
                    where rc.resource_id = r.id order by c.sort_order) as categories
            from resource r join source s on s.code = r.source
            """;

    private ResourceRows() {
    }

    static ResourceView view(ResultSet rs) throws SQLException {
        double latitude = rs.getDouble("latitude");
        ResourceInput.Point location = rs.wasNull() ? null : new ResourceInput.Point(latitude, rs.getDouble("longitude"));
        ResourceInput input = new ResourceInput(
                ResourceType.valueOf(rs.getString("type")),
                rs.getString("name"),
                rs.getString("summary"),
                strings(rs.getArray("categories")),
                enums(rs.getArray("dementia_types"), DementiaType::valueOf),
                enums(rs.getArray("formats"), Format::valueOf),
                rs.getString("market"),
                rs.getString("county"),
                location,
                rs.getString("address_line"),
                rs.getString("city"),
                rs.getString("region"),
                rs.getString("postal_code"),
                rs.getString("phone"),
                rs.getString("website"),
                rs.getString("email"),
                rs.getString("hours"),
                rs.getString("source_url"),
                rs.getString("ownership") == null ? null : Ownership.valueOf(rs.getString("ownership")),
                rs.getString("disclosure"));
        return new ResourceView(
                rs.getObject("id", UUID.class),
                rs.getString("source"),
                rs.getString("source_name"),
                rs.getString("source_id"),
                ResourceStatus.valueOf(rs.getString("status")),
                rs.getLong("version"),
                instant(rs, "last_verified_at"),
                rs.getObject("last_verified_by", UUID.class),
                instant(rs, "created_at"),
                instant(rs, "updated_at"),
                input);
    }

    /** What families see of a listing. */
    static Listing listing(ResourceView v, Map<String, String> categoryLabels, Double distanceMiles) {
        ResourceInput r = v.resource();
        List<Category> categories = r.categories().stream().map(c -> new Category(c, categoryLabels.getOrDefault(c, c))).toList();
        return new Listing(v.id(), r.type(), r.name(), r.summary(), categories, r.dementiaTypes(), r.formats(), r.market(),
                r.county(), r.location(), r.addressLine(), r.city(), r.region(), r.postalCode(), r.phone(), r.website(),
                r.email(), r.hours(), r.ownership(), r.disclosure(),
                new Listing.Source(v.source(), v.sourceName(), r.sourceUrl()), v.lastVerifiedAt(),
                v.status() == ResourceStatus.STALE, distanceMiles);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime t = rs.getObject(column, OffsetDateTime.class);
        return t == null ? null : t.toInstant();
    }

    private static List<String> strings(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        return List.copyOf(Arrays.asList((String[]) array.getArray()));
    }

    private static <E> List<E> enums(Array array, Function<String, E> parse) throws SQLException {
        List<E> out = new ArrayList<>();
        for (String s : strings(array)) {
            out.add(parse.apply(s));
        }
        return List.copyOf(out);
    }
}
