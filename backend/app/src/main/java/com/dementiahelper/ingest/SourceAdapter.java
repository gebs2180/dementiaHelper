package com.dementiahelper.ingest;

import com.dementiahelper.directory.ResourceInput;
import java.util.List;

/** Reads one official source and turns its records into listings. Fetching only: {@link SyncEngine} decides what changes. */
interface SourceAdapter {

    /** The {@code source.code} it fills (V6). */
    String source();

    /** Its API's settings: schedule, politeness and how long its data counts as fresh. */
    IngestProperties.Api api();

    /** Reads everything the source currently has for the pilot. Throws when the read is incomplete. */
    Fetch fetch();

    /**
     * One source record as a listing.
     *
     * @param needsReview  goes to the review queue as a new listing instead of live (e.g. a trial open to remote
     *                     participants: whether it suits families nationally is a person's call)
     * @param reviewNote   why, for the reviewer
     */
    record Record(String sourceId, ResourceInput input, boolean needsReview, String reviewNote) {

        static Record live(String sourceId, ResourceInput input) {
            return new Record(sourceId, input, false, null);
        }
    }

    /**
     * What a run read.
     *
     * @param fetched how many source records it read, before filtering
     * @param records the ones that belong in the directory, one per source id
     * @param skipped how many it left out (outside the pilot, not dementia-related, unusable)
     */
    record Fetch(int fetched, List<Record> records, int skipped) {
    }
}
