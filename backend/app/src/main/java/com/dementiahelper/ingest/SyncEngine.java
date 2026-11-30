package com.dementiahelper.ingest;

import com.dementiahelper.directory.Directory;
import com.dementiahelper.directory.ResourceInput;
import com.dementiahelper.directory.ResourceStatus;
import com.dementiahelper.directory.ResourceView;
import com.dementiahelper.review.ProposedChanges;
import com.dementiahelper.review.ProposedChanges.Kind;
import com.dementiahelper.review.ProposedChanges.Proposal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Applies what a source run read to the directory. The source is the authority for its own records, so most changes
 * go live at once; the ones a person should look at go to the review queue instead:
 *
 * <ul>
 *   <li><b>New record:</b> goes live, unless the adapter flagged it for review (then a CREATE proposal).
 *   <li><b>Same as the listing:</b> the listing counts as verified as of this run.
 *   <li><b>Changed:</b> applied, unless the phone number, ZIP code or location (by more than a mile) changed. Those
 *       could be a data error that sends a family to the wrong place, so they become an UPDATE proposal and the
 *       listing is not confirmed until a reviewer decides.
 *   <li><b>Gone from the source:</b> a RETIRE proposal. Never retired automatically.
 * </ul>
 *
 * A reviewer's earlier rejection of the same change isn't asked again (a rejected update counts as confirming the
 * listing as it is); a pending proposal from a person blocks a
 * source proposal for that listing (the person's wins), and a source's own pending proposal is superseded by newer
 * data. Retired listings are never brought back. A run that reads less than half of the source's current listings is
 * refused as incomplete before anything changes.
 */
@Component
class SyncEngine {

    private static final Logger log = LoggerFactory.getLogger(SyncEngine.class);

    /** Below this many listings, a smaller read is believable (a few trials closing) and the guard is off. */
    static final int GUARD_MIN_LISTINGS = 20;
    /** A move further than this is a big change. */
    static final double BIG_MOVE_MILES = 1.0;

    private final Directory directory;
    private final ProposedChanges proposals;

    SyncEngine(Directory directory, ProposedChanges proposals) {
        this.directory = directory;
        this.proposals = proposals;
    }

    /** Applies {@code fetch} from {@code source}, as of {@code syncedAt}. Throws, changing nothing, if the read looks incomplete. */
    SyncRuns.Counts apply(String source, SourceAdapter.Fetch fetch, UUID runId, Instant syncedAt) {
        Map<String, ResourceView> existing = new HashMap<>();
        directory.fromSource(source).forEach(v -> existing.put(v.sourceId(), v));
        long shown = existing.values().stream().filter(SyncEngine::shown).count();
        if (shown >= GUARD_MIN_LISTINGS && fetch.records().size() * 2L < shown) {
            throw new SourceClient.FetchException("Read " + fetch.records().size() + " records but " + source + " has "
                    + shown + " listings: refusing an incomplete read", null);
        }
        Map<String, Proposal> pending = proposals.pendingFromSource(source);
        Tally t = new Tally();
        t.skipped = fetch.skipped();
        Set<String> seen = new HashSet<>();
        List<String> confirmed = new ArrayList<>();

        for (SourceAdapter.Record record : fetch.records()) {
            if (!seen.add(record.sourceId())) {
                continue;
            }
            try {
                apply(source, record, existing.get(record.sourceId()), pending.get(record.sourceId()), runId, syncedAt,
                        t, confirmed);
            } catch (ResponseStatusException e) {
                // Fails validation, or the listing changed under us: leave it for the next run.
                log.warn("Sync of {} skipped {}: {}", source, record.sourceId(), e.getReason());
                t.skipped++;
            } catch (DataAccessException e) {
                // One bad row (e.g. a constraint) shouldn't fail the run after others were already written.
                log.warn("Sync of {} skipped {}", source, record.sourceId(), e);
                t.skipped++;
            }
        }

        for (ResourceView gone : existing.values()) {
            if (seen.contains(gone.sourceId()) || !shown(gone)) {
                continue;
            }
            Proposal p = pending.get(gone.sourceId());
            if (p != null && (p.proposedBy() != null || p.kind() == Kind.RETIRE)) {
                continue;
            }
            if (proposals.wasRejected(source, gone.sourceId(), Kind.RETIRE, gone.resource())) {
                continue;
            }
            if (p != null) {
                proposals.supersedeFromSource(source, gone.sourceId());
            }
            proposals.proposeFromSource(Kind.RETIRE, gone.id(), source, gone.sourceId(), runId, null, null,
                    "No longer in the source's data. Check whether it closed or moved before retiring it.");
            t.proposed++;
        }
        // New records proposed earlier that the source no longer has.
        for (Proposal p : pending.values()) {
            if (p.kind() == Kind.CREATE && p.proposedBy() == null && !seen.contains(p.sourceId())) {
                proposals.supersedeFromSource(source, p.sourceId());
            }
        }
        directory.confirmSync(source, confirmed, syncedAt);
        return new SyncRuns.Counts(fetch.fetched(), t.created, t.updated, t.unchanged, t.proposed, t.skipped);
    }

    private void apply(String source, SourceAdapter.Record record, ResourceView current, Proposal pending, UUID runId,
                       Instant syncedAt, Tally t, List<String> confirmed) {
        String id = record.sourceId();
        ResourceInput incoming = directory.validate(record.input());
        boolean sourcePending = pending != null && pending.proposedBy() == null;

        if (current == null) {
            if (!record.needsReview()) {
                if (sourcePending) {
                    proposals.supersedeFromSource(source, id);
                }
                directory.createFromSync(source, id, incoming, syncedAt);
                t.created++;
                return;
            }
            if (pending != null && (!sourcePending || pending.proposed().equals(incoming))) {
                t.unchanged++; // already waiting for a reviewer
                return;
            }
            if (proposals.wasRejected(source, id, Kind.CREATE, incoming)) {
                t.skipped++;
                return;
            }
            if (sourcePending) {
                proposals.supersedeFromSource(source, id);
            }
            proposals.proposeFromSource(Kind.CREATE, null, source, id, runId, incoming, null, record.reviewNote());
            t.proposed++;
            return;
        }

        if (current.status() == ResourceStatus.RETIRED || current.status() == ResourceStatus.DRAFT) {
            t.skipped++;
            return;
        }
        ResourceInput merged = merge(incoming, current.resource());
        if (merged.equals(current.resource())) {
            if (sourcePending && pending.kind() == Kind.RETIRE) {
                proposals.supersedeFromSource(source, id); // it's back
            }
            confirmed.add(id);
            t.unchanged++;
            return;
        }
        String big = bigChange(current.resource(), merged);
        if (big == null) {
            if (sourcePending) {
                proposals.supersedeFromSource(source, id);
            }
            directory.applySync(current.id(), merged, syncedAt);
            t.updated++;
            return;
        }
        if (pending != null && (!sourcePending || (pending.kind() == Kind.UPDATE && pending.proposed().equals(merged)))) {
            t.unchanged++; // a person's proposal, or this same change, is already waiting
            return;
        }
        if (proposals.wasRejected(source, id, Kind.UPDATE, merged)) {
            // A reviewer kept the listing as it is over this exact change: it stays verified, or it would go stale.
            confirmed.add(id);
            t.unchanged++;
            return;
        }
        if (sourcePending) {
            proposals.supersedeFromSource(source, id);
        }
        proposals.proposeFromSource(Kind.UPDATE, current.id(), source, id, runId, merged, null,
                "The source changed " + big + ". Check it before families are sent there.");
        t.proposed++;
    }

    /** The source's details, keeping who-runs-it and disclosure that a reviewer set when the source gives none. */
    static ResourceInput merge(ResourceInput incoming, ResourceInput current) {
        if ((incoming.ownership() != null || current.ownership() == null)
                && (incoming.disclosure() != null || current.disclosure() == null)) {
            return incoming;
        }
        return new ResourceInput(incoming.type(), incoming.name(), incoming.summary(), incoming.categories(),
                incoming.dementiaTypes(), incoming.formats(), incoming.market(), incoming.county(), incoming.location(),
                incoming.addressLine(), incoming.city(), incoming.region(), incoming.postalCode(), incoming.phone(),
                incoming.website(), incoming.email(), incoming.hours(), incoming.sourceUrl(),
                incoming.ownership() != null ? incoming.ownership() : current.ownership(),
                incoming.disclosure() != null ? incoming.disclosure() : current.disclosure());
    }

    /** What makes this change one a person should check, or null when it can go live. */
    static String bigChange(ResourceInput before, ResourceInput after) {
        List<String> what = new ArrayList<>();
        if (before.phone() != null && !Objects.equals(Fields.digits(before.phone()), Fields.digits(after.phone()))) {
            what.add("the phone number");
        }
        if (before.postalCode() != null && !Objects.equals(before.postalCode(), after.postalCode())) {
            what.add("the ZIP code");
        }
        if (before.location() != null && after.location() != null
                && Geo.miles(before.location(), after.location()) > BIG_MOVE_MILES) {
            what.add("the location (by more than a mile)");
        } else if (before.location() != null && after.location() == null) {
            what.add("the location (removed)");
        }
        return what.isEmpty() ? null : String.join(" and ", what);
    }

    private static boolean shown(ResourceView v) {
        return v.status() == ResourceStatus.LIVE || v.status() == ResourceStatus.STALE;
    }

    private static final class Tally {
        int created;
        int updated;
        int unchanged;
        int proposed;
        int skipped;
    }
}
