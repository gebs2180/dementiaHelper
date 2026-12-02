package com.dementiahelper.directory;

import com.dementiahelper.api.ApiException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * "Good places to start" (Zach, 2026-12-02): up to {@value #MAX} listings per category that an admin highlights at the
 * top of a topic, each with a short reason families see. Only services whose job is pointing families to other help
 * qualify, never one provider over its competitors: a provider, facility or study can't be highlighted, and the admin
 * screen shows the rule. Families see a highlight only while its listing is live (not stale) and fits their search
 * ({@link Search}).
 */
@Service
class Highlights {

    static final int MAX = 3;
    static final int MAX_REASON = 120;

    /**
     * Kinds of listing that can't be a good place to start: each is one provider among competitors (or a study), not a
     * service that points families to other help.
     */
    static final Set<ResourceType> NOT_ELIGIBLE = Set.of(ResourceType.PROVIDER, ResourceType.FACILITY, ResourceType.TRIAL);

    enum Error { TOO_MANY, NOT_ELIGIBLE }

    /** One highlight to set: the listing, and the reason families see. */
    record Choice(UUID resourceId, String reason) {
    }

    /**
     * A highlight as admins see it.
     *
     * @param position  1 to 3, the order families see them in
     * @param shown     families can see it now: the listing is live (not stale) and still in this category. Even then
     *                  it is left out of a search it doesn't fit (another county, say)
     */
    record AdminHighlight(int position, UUID resourceId, String name, ResourceType type, ResourceStatus status,
                          boolean shown, String reason, Instant setAt) {
    }

    /** A category and its highlights, in order. */
    record CategoryHighlights(String category, String label, List<AdminHighlight> highlights) {
    }

    private final JdbcClient jdbc;
    private final Directory directory;
    private final JsonMapper json;

    Highlights(JdbcClient jdbc, Directory directory, JsonMapper json) {
        this.jdbc = jdbc;
        this.directory = directory;
        this.json = json;
    }

    /** Every category, in the order families see them, with its highlights (often none). */
    @Transactional(readOnly = true)
    List<CategoryHighlights> all() {
        Map<String, List<AdminHighlight>> byCategory = rows(null);
        return directory.categories().stream()
                .map(c -> new CategoryHighlights(c.code(), c.label(), byCategory.getOrDefault(c.code(), List.of())))
                .toList();
    }

    /** One category's highlights. 404 for an unknown category. */
    @Transactional(readOnly = true)
    CategoryHighlights get(String category) {
        String label = label(category);
        return new CategoryHighlights(category, label, rows(category).getOrDefault(category, List.of()));
    }

    /**
     * Replaces a category's highlights with {@code choices}, in that order: setting, reordering and removing are all
     * this. Each listing must be live (not stale or retired; one already highlighted here may stay while stale), in the
     * category, and not a provider, facility or study;
     * each reason 1 to {@value #MAX_REASON} characters. A highlight kept with the same reason keeps who set it and
     * when. Recorded in {@code category_highlight_change}.
     */
    @Transactional
    CategoryHighlights set(String category, List<Choice> choices, UUID by) {
        String label = label(category);
        lock(category);
        write(category, validate(category, choices == null ? List.of() : choices), by);
        return new CategoryHighlights(category, label, rows(category).getOrDefault(category, List.of()));
    }

    /**
     * Removes one highlight; the ones after it move up. The others are kept as they are, even one that has gone stale
     * since. 404 if that listing isn't highlighted in the category.
     */
    @Transactional
    CategoryHighlights remove(String category, UUID resourceId, UUID by) {
        String label = label(category);
        lock(category);
        List<Choice> current = new ArrayList<>();
        jdbc.sql("select resource_id, reason from category_highlight where category = :category order by position")
                .param("category", category)
                .query(rs -> {
                    current.add(new Choice(rs.getObject("resource_id", UUID.class), rs.getString("reason")));
                });
        List<Choice> remaining = current.stream().filter(c -> !c.resourceId().equals(resourceId)).toList();
        if (remaining.size() == current.size()) {
            throw new ApiException(HttpStatus.NOT_FOUND, Directory.Error.NOT_FOUND,
                    "That listing isn't highlighted in " + label + ".");
        }
        write(category, remaining, by);
        return new CategoryHighlights(category, label, rows(category).getOrDefault(category, List.of()));
    }

    private record Previous(String reason, UUID setBy, Timestamp setAt) {
    }

    /** Replaces the category's rows with {@code choices} (already checked), positions 1, 2, 3, and records the change. */
    private void write(String category, List<Choice> choices, UUID by) {
        Map<UUID, Previous> before = new HashMap<>();
        jdbc.sql("select resource_id, reason, set_by, set_at from category_highlight where category = :category")
                .param("category", category)
                .query(rs -> {
                    before.put(rs.getObject("resource_id", UUID.class), new Previous(rs.getString("reason"),
                            rs.getObject("set_by", UUID.class), rs.getTimestamp("set_at")));
                });
        jdbc.sql("delete from category_highlight where category = :category").param("category", category).update();
        Timestamp now = Timestamp.from(Instant.now());
        for (int i = 0; i < choices.size(); i++) {
            Choice c = choices.get(i);
            Previous was = before.get(c.resourceId());
            boolean same = was != null && was.reason().equals(c.reason());
            jdbc.sql("""
                            insert into category_highlight (category, resource_id, position, reason, set_by, set_at)
                            values (:category, :resourceId, :position, :reason, :by, :setAt)
                            """)
                    .param("category", category)
                    .param("resourceId", c.resourceId())
                    .param("position", i + 1)
                    .param("reason", c.reason())
                    .param("by", same ? was.setBy() : by, Types.OTHER)
                    .param("setAt", same ? was.setAt() : now)
                    .update();
        }
        record(category, choices, by, now);
    }

    private List<Choice> validate(String category, List<Choice> choices) {
        if (choices.size() > MAX) {
            throw new ApiException(HttpStatus.BAD_REQUEST, Error.TOO_MANY,
                    "A topic can have at most " + MAX + " good places to start.");
        }
        Set<UUID> already = new HashSet<>(jdbc.sql("select resource_id from category_highlight where category = :category")
                .param("category", category).query(UUID.class).list());
        List<Choice> clean = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        for (Choice c : choices) {
            if (c == null || c.resourceId() == null) {
                throw Directory.invalid("Each highlight needs a listing.");
            }
            if (!seen.add(c.resourceId())) {
                throw Directory.invalid("A listing can be highlighted only once in a topic.");
            }
            String reason = c.reason() == null ? "" : c.reason().strip().replaceAll("\\s+", " ");
            if (reason.isEmpty()) {
                throw Directory.invalid("Each highlight needs a reason families will read.");
            }
            if (reason.length() > MAX_REASON) {
                throw Directory.invalid("A reason can be at most " + MAX_REASON + " characters.");
            }
            ResourceView r = directory.find(c.resourceId()).orElseThrow(Directory::notFound);
            // One already highlighted here may stay while it is stale (families don't see it until it is re-verified),
            // so a stale one doesn't block reordering or editing the others. A new one must be live.
            boolean kept = already.contains(c.resourceId()) && r.status() == ResourceStatus.STALE;
            if (r.status() != ResourceStatus.LIVE && !kept) {
                throw new ApiException(HttpStatus.CONFLICT, Error.NOT_ELIGIBLE, r.resource().name()
                        + " isn't live (it is " + r.status().name().toLowerCase() + "). Only live listings can be highlighted.");
            }
            if (!r.resource().categories().contains(category)) {
                throw new ApiException(HttpStatus.CONFLICT, Error.NOT_ELIGIBLE,
                        r.resource().name() + " isn't listed in this topic.");
            }
            if (NOT_ELIGIBLE.contains(r.resource().type())) {
                throw new ApiException(HttpStatus.CONFLICT, Error.NOT_ELIGIBLE, r.resource().name()
                        + " is one provider among others. Only services that point families to other help can be highlighted.");
            }
            clean.add(new Choice(c.resourceId(), reason));
        }
        return clean;
    }

    private String label(String category) {
        String label = category == null ? null : directory.categoryLabels().get(category);
        if (label == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, Directory.Error.NOT_FOUND, "There is no topic called " + category);
        }
        return label;
    }

    /** One writer per category at a time, so two admins saving at once can't end up with more than three. */
    private void lock(String category) {
        jdbc.sql("select code from category where code = :category for update").param("category", category)
                .query(String.class).single();
    }

    private void record(String category, List<Choice> now, UUID by, Timestamp at) {
        List<Map<String, Object>> list = now.stream()
                .<Map<String, Object>>map(c -> Map.of("resourceId", c.resourceId().toString(), "reason", c.reason()))
                .toList();
        jdbc.sql("""
                        insert into category_highlight_change (id, category, highlights, changed_by, changed_at)
                        values (:id, :category, cast(:highlights as jsonb), :by, :at)
                        """)
                .param("id", UUID.randomUUID())
                .param("category", category)
                .param("highlights", json.writeValueAsString(list))
                .param("by", by, Types.OTHER)
                .param("at", at)
                .update();
    }

    /** Highlights by category, in order; all categories when {@code category} is null. */
    private Map<String, List<AdminHighlight>> rows(String category) {
        Map<String, List<AdminHighlight>> byCategory = new LinkedHashMap<>();
        jdbc.sql("""
                        select h.category, h.position, h.resource_id, h.reason, h.set_at, r.name, r.type, r.status,
                          exists (select 1 from resource_category rc
                                  where rc.resource_id = r.id and rc.category = h.category) as in_category
                        from category_highlight h join resource r on r.id = h.resource_id
                        where (cast(:category as text) is null or h.category = :category)
                        order by h.category, h.position
                        """)
                .param("category", category, Types.VARCHAR)
                .query(rs -> {
                    ResourceStatus status = ResourceStatus.valueOf(rs.getString("status"));
                    byCategory.computeIfAbsent(rs.getString("category"), k -> new ArrayList<>()).add(new AdminHighlight(
                            rs.getInt("position"),
                            rs.getObject("resource_id", UUID.class),
                            rs.getString("name"),
                            ResourceType.valueOf(rs.getString("type")),
                            status,
                            status == ResourceStatus.LIVE && rs.getBoolean("in_category"),
                            rs.getString("reason"),
                            rs.getTimestamp("set_at").toInstant()));
                });
        return byCategory;
    }
}
