package com.dementiahelper.review;

import com.dementiahelper.api.ApiException;
import com.dementiahelper.directory.Directory;
import com.dementiahelper.directory.ResourceInput;
import com.dementiahelper.directory.ResourceStatus;
import com.dementiahelper.directory.ResourceView;
import java.lang.reflect.RecordComponent;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * The review queue. A proposed change (from a reviewer, or later from a crawler or LLM extraction) waits here and
 * reaches families only when a different person approves it (CLAUDE.md, non-negotiables). Approving applies it
 * through {@link Directory} in the same transaction, so a change is either approved and live or neither.
 *
 * <p>No access checks here: the routes decide who may call what (SecurityConfig). The one rule enforced here is that
 * nobody approves their own proposal.
 */
@Service
public class ProposedChanges {

    public enum Kind { CREATE, UPDATE, RETIRE }

    public enum Status { PENDING, APPROVED, REJECTED, SUPERSEDED }

    /** Codes the web app can branch on. */
    public enum Error { NOT_FOUND, NOT_PENDING, ALREADY_PENDING, OWN_PROPOSAL, INVALID }

    /**
     * One proposed change.
     *
     * @param resourceId  the listing it changes; for CREATE, null until approved
     * @param proposed    the listing as proposed; for RETIRE, the listing as it was when proposed
     * @param extractedBy the model that extracted it, when an LLM did
     * @param proposedBy  the person who proposed it; null when it came from a source
     * @param baseVersion the listing's version when proposed; null for CREATE
     * @param verifiedAt  when the proposer checked it against its source page (the seed list); null if not recorded
     */
    public record Proposal(UUID id, Kind kind, UUID resourceId, String source, String sourceId, ResourceInput proposed,
                           String extractedBy, UUID proposedBy, String proposalNote, Long baseVersion, Status status,
                           Instant createdAt, UUID reviewedBy, Instant reviewedAt, String reviewNote, Instant verifiedAt) {
    }

    /**
     * A proposal with what a reviewer needs to decide.
     *
     * @param current       the listing as it is now; null for CREATE
     * @param changedFields the fields of {@code proposal.proposed} that differ from {@code current}
     * @param listingChangedSinceProposed the listing was edited after this was proposed, so the change may undo it
     */
    public record Review(Proposal proposal, ResourceView current, List<String> changedFields,
                         boolean listingChangedSinceProposed) {
    }

    private final JdbcClient jdbc;
    private final Directory directory;
    private final JsonMapper json;

    ProposedChanges(JdbcClient jdbc, Directory directory, JsonMapper json) {
        this.jdbc = jdbc;
        this.directory = directory;
        this.json = json;
    }

    /**
     * A person proposes a change. CREATE takes a new listing; UPDATE takes the whole listing as it should be; RETIRE
     * takes no listing. 409 ({@link Error#ALREADY_PENDING}) if a change to that listing is already waiting.
     */
    @Transactional
    public Proposal proposeByPerson(Kind kind, UUID resourceId, ResourceInput input, String note, UUID proposedBy) {
        Objects.requireNonNull(proposedBy, "proposedBy");
        return switch (kind) {
            case CREATE -> {
                if (resourceId != null) {
                    throw invalid("A new listing has no resourceId");
                }
                yield insert(kind, null, Directory.HAND_SOURCE, UUID.randomUUID().toString(), null, required(input), null,
                        proposedBy, note, null, null);
            }
            case UPDATE, RETIRE -> {
                ResourceView current = changeable(resourceId);
                ResourceInput proposed = kind == Kind.UPDATE ? required(input) : current.resource();
                yield insert(kind, current.id(), current.source(), current.sourceId(), null, proposed, null, proposedBy,
                        note, current.version(), null);
            }
        };
    }

    /**
     * A source proposes a change it may not publish itself (anything crawled or LLM-extracted): for the ingest
     * module. For CREATE, {@code resourceId} is null; {@code (source, sourceId)} identifies the listing either way.
     */
    @Transactional
    public Proposal proposeFromSource(Kind kind, UUID resourceId, String source, String sourceId, UUID syncRunId,
                                      ResourceInput input, String extractedBy) {
        return proposeFromSource(kind, resourceId, source, sourceId, syncRunId, input, extractedBy, null);
    }

    /** As above, with a note telling the reviewer why it needs a person (e.g. "the phone number changed"). */
    @Transactional
    public Proposal proposeFromSource(Kind kind, UUID resourceId, String source, String sourceId, UUID syncRunId,
                                      ResourceInput input, String extractedBy, String note) {
        if (kind == Kind.CREATE) {
            if (resourceId != null) {
                throw invalid("A new listing has no resourceId");
            }
            if (directory.hasListing(source, sourceId)) {
                throw invalid("This source record already has a listing: propose an UPDATE");
            }
            return insert(kind, null, source, sourceId, syncRunId, required(input), extractedBy, null, note, null, null);
        }
        ResourceView current = changeable(resourceId);
        if (!current.source().equals(source) || !current.sourceId().equals(sourceId)) {
            throw invalid("The listing came from a different source record");
        }
        ResourceInput proposed = kind == Kind.UPDATE ? required(input) : current.resource();
        return insert(kind, current.id(), source, sourceId, syncRunId, proposed, extractedBy, null, note, current.version(),
                null);
    }

    /**
     * A source proposes a new listing that its proposer checked by hand against a source page on {@code verifiedAt}
     * (the seed list, for the ingest module). It still waits for a reviewer like any other source's proposal.
     */
    @Transactional
    public Proposal proposeCreateFromSource(String source, String sourceId, ResourceInput input, String note,
                                            Instant verifiedAt) {
        if (directory.hasListing(source, sourceId)) {
            throw invalid("This source record already has a listing: propose an UPDATE");
        }
        return insert(Kind.CREATE, null, source, sourceId, null, required(input), null, null, note, null, verifiedAt);
    }

    /** Every change a source proposed for one of its records, newest first: for a re-import deciding what to do. */
    @Transactional(readOnly = true)
    public List<Proposal> fromSourceRecord(String source, String sourceId) {
        return jdbc.sql("select * from proposed_change where source = :source and source_id = :sourceId order by created_at desc, id")
                .param("source", source).param("sourceId", sourceId)
                .query((rs, n) -> proposal(rs)).list();
    }

    /**
     * A source's pending changes, by source record id: for a sync deciding what to propose (ingest). There is at most
     * one per record ({@code proposed_change_one_pending}).
     */
    @Transactional(readOnly = true)
    public Map<String, Proposal> pendingFromSource(String source) {
        Map<String, Proposal> pending = new HashMap<>();
        jdbc.sql("select * from proposed_change where source = :source and status = 'PENDING'")
                .param("source", source)
                .query((rs, n) -> proposal(rs)).list()
                .forEach(p -> pending.put(p.sourceId(), p));
        return pending;
    }

    /**
     * Whether a reviewer already rejected this exact change to this source record, so a sync doesn't ask again every
     * run. For RETIRE, {@code proposed} is the listing as it is now.
     */
    @Transactional(readOnly = true)
    public boolean wasRejected(String source, String sourceId, Kind kind, ResourceInput proposed) {
        return jdbc.sql("""
                        select * from proposed_change
                        where source = :source and source_id = :sourceId and kind = :kind and status = 'REJECTED'
                        """)
                .param("source", source).param("sourceId", sourceId).param("kind", kind.name())
                .query((rs, n) -> proposal(rs)).list()
                .stream().anyMatch(p -> p.proposed().equals(proposed));
    }

    /**
     * Withdraws a source's pending change to a record because newer source data replaces it (ingest): it leaves the
     * queue as SUPERSEDED, undecided. Returns whether there was one.
     */
    @Transactional
    public boolean supersedeFromSource(String source, String sourceId) {
        return jdbc.sql("""
                        update proposed_change set status = 'SUPERSEDED'
                        where source = :source and source_id = :sourceId and status = 'PENDING' and proposed_by is null
                        """)
                .param("source", source).param("sourceId", sourceId).update() > 0;
    }

    /** The queue: pending changes oldest first, or the decided ones newest first. */
    @Transactional(readOnly = true)
    public List<Review> list(Status status, int limit) {
        Status s = status == null ? Status.PENDING : status;
        String order = s == Status.PENDING ? "created_at asc, id" : "coalesce(reviewed_at, created_at) desc, id";
        return jdbc.sql("select * from proposed_change where status = :status order by " + order + " limit :limit")
                .param("status", s.name())
                .param("limit", Math.clamp(limit, 1, 500))
                .query((rs, n) -> proposal(rs)).list()
                .stream().map(this::review).toList();
    }

    @Transactional(readOnly = true)
    public Review get(UUID id) {
        return review(find(id));
    }

    /**
     * Approves a pending change and applies it. For UPDATE and RETIRE, {@code resourceVersion} is the listing's
     * version the reviewer looked at: if the listing changed since, nothing is applied (409), so a reviewer never
     * approves something other than what they saw. 403 ({@link Error#OWN_PROPOSAL}) for the person who proposed it.
     */
    @Transactional
    public Review approve(UUID id, Long resourceVersion, String note, UUID reviewer) {
        Proposal p = find(id);
        if (p.status() != Status.PENDING) {
            throw notPending(p);
        }
        if (reviewer.equals(p.proposedBy())) {
            throw new ApiException(HttpStatus.FORBIDDEN, Error.OWN_PROPOSAL,
                    "Someone else needs to review a change you proposed.");
        }
        if (p.kind() != Kind.CREATE && resourceVersion == null) {
            throw invalid("resourceVersion is required: the version of the listing you reviewed");
        }
        // Claim it first: a second approval of the same change waits on this row and then finds it decided.
        decide(p, Status.APPROVED, note, reviewer);
        UUID resourceId = switch (p.kind()) {
            case CREATE -> directory.createLive(p.source(), p.sourceId(), p.proposed(), reviewer, p.verifiedAt()).id();
            case UPDATE -> directory.update(p.resourceId(), resourceVersion, p.proposed(), true, reviewer).id();
            case RETIRE -> directory.retire(p.resourceId(), resourceVersion).id();
        };
        if (p.kind() == Kind.CREATE) {
            jdbc.sql("update proposed_change set resource_id = :resourceId where id = :id")
                    .param("resourceId", resourceId).param("id", id).update();
        }
        return get(id);
    }

    /** Rejects a pending change: nothing about the listing changes. The proposer may withdraw their own this way. */
    @Transactional
    public Review reject(UUID id, String note, UUID reviewer) {
        Proposal p = find(id);
        if (p.status() != Status.PENDING) {
            throw notPending(p);
        }
        decide(p, Status.REJECTED, note, reviewer);
        return get(id);
    }

    private void decide(Proposal p, Status status, String note, UUID reviewer) {
        int updated = jdbc.sql("""
                        update proposed_change set status = :status, reviewed_by = :reviewer, reviewed_at = now(),
                          review_note = :note
                        where id = :id and status = 'PENDING'
                        """)
                .param("status", status.name())
                .param("reviewer", reviewer)
                .param("note", blankToNull(note), Types.VARCHAR)
                .param("id", p.id())
                .update();
        if (updated == 0) {
            throw notPending(find(p.id()));
        }
    }

    private Proposal insert(Kind kind, UUID resourceId, String source, String sourceId, UUID syncRunId,
                            ResourceInput input, String extractedBy, UUID proposedBy, String note, Long baseVersion,
                            Instant verifiedAt) {
        if (note != null && note.length() > 1000) {
            throw invalid("note: at most 1000 characters");
        }
        // RETIRE publishes nothing new, so a listing that no longer passes today's rules can still be taken down.
        ResourceInput proposed = kind == Kind.RETIRE ? input : directory.validate(input);
        boolean pending = jdbc.sql("select count(*) from proposed_change where source = :source and source_id = :sourceId and status = 'PENDING'")
                .param("source", source).param("sourceId", sourceId).query(Integer.class).single() > 0;
        if (pending) {
            throw new ApiException(HttpStatus.CONFLICT, Error.ALREADY_PENDING,
                    "A change to this listing is already waiting for review. Review that one first.");
        }
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                        insert into proposed_change (id, kind, resource_id, source, source_id, sync_run_id, proposed,
                          extracted_by, status, created_at, proposed_by, proposal_note, base_version, verified_at)
                        values (:id, :kind, :resourceId, :source, :sourceId, :syncRunId, cast(:proposed as jsonb),
                          :extractedBy, 'PENDING', :now, :proposedBy, :note, :baseVersion, :verifiedAt)
                        """)
                .param("id", id)
                .param("kind", kind.name())
                .param("resourceId", resourceId, Types.OTHER)
                .param("source", source)
                .param("sourceId", sourceId)
                .param("syncRunId", syncRunId, Types.OTHER)
                .param("proposed", json.writeValueAsString(proposed))
                .param("extractedBy", extractedBy, Types.VARCHAR)
                .param("now", Timestamp.from(Instant.now()))
                .param("proposedBy", proposedBy, Types.OTHER)
                .param("note", blankToNull(note), Types.VARCHAR)
                .param("baseVersion", baseVersion, Types.BIGINT)
                .param("verifiedAt", verifiedAt == null ? null : Timestamp.from(verifiedAt), Types.TIMESTAMP)
                .update();
        return find(id);
    }

    private ResourceView changeable(UUID resourceId) {
        if (resourceId == null) {
            throw invalid("resourceId is required");
        }
        ResourceView current = directory.get(resourceId);
        if (current.status() == ResourceStatus.RETIRED) {
            throw invalid("This listing was retired and can't be changed");
        }
        return current;
    }

    private Proposal find(UUID id) {
        return jdbc.sql("select * from proposed_change where id = :id").param("id", id)
                .query((rs, n) -> proposal(rs)).optional()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, Error.NOT_FOUND, "We couldn't find that change."));
    }

    private Review review(Proposal p) {
        ResourceView current = p.resourceId() == null ? null : directory.find(p.resourceId()).orElse(null);
        List<String> changed = new ArrayList<>();
        if (p.kind() == Kind.RETIRE) {
            changed.add("status");
        } else {
            for (RecordComponent c : ResourceInput.class.getRecordComponents()) {
                Object proposed = value(c, p.proposed());
                Object now = current == null ? null : value(c, current.resource());
                if (!Objects.equals(proposed, now)) {
                    changed.add(c.getName());
                }
            }
        }
        boolean changedSince = current != null && p.baseVersion() != null && current.version() != p.baseVersion();
        return new Review(p, current, List.copyOf(changed), changedSince);
    }

    private static Object value(RecordComponent c, ResourceInput r) {
        try {
            return c.getAccessor().invoke(r);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private Proposal proposal(ResultSet rs) throws SQLException {
        long base = rs.getLong("base_version");
        Long baseVersion = rs.wasNull() ? null : base;
        return new Proposal(
                rs.getObject("id", UUID.class),
                Kind.valueOf(rs.getString("kind")),
                rs.getObject("resource_id", UUID.class),
                rs.getString("source"),
                rs.getString("source_id"),
                json.readValue(rs.getString("proposed"), ResourceInput.class),
                rs.getString("extracted_by"),
                rs.getObject("proposed_by", UUID.class),
                rs.getString("proposal_note"),
                baseVersion,
                Status.valueOf(rs.getString("status")),
                instant(rs, "created_at"),
                rs.getObject("reviewed_by", UUID.class),
                instant(rs, "reviewed_at"),
                rs.getString("review_note"),
                instant(rs, "verified_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime t = rs.getObject(column, OffsetDateTime.class);
        return t == null ? null : t.toInstant();
    }

    private static ResourceInput required(ResourceInput input) {
        if (input == null) {
            throw invalid("resource is required");
        }
        return input;
    }

    private static ApiException notPending(Proposal p) {
        return new ApiException(HttpStatus.CONFLICT, Error.NOT_PENDING, "This change was already " + p.status().name().toLowerCase() + ".");
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, Error.INVALID, message);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
