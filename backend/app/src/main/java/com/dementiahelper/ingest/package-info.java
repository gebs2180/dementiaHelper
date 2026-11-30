/**
 * Pulls official data in: ClinicalTrials.gov, the NPI Registry and three CMS Provider Data datasets, each behind a
 * {@link com.dementiahelper.ingest.SourceAdapter}. Runs are queued and recorded in {@code sync_run} ({@code SyncRuns},
 * Postgres as the queue); {@code SyncEngine} decides what applies directly and what becomes a proposed change for
 * review; {@code SyncWorker} owns the stale rule for API listings. Crawled or LLM-extracted sources (phase 2) only ever
 * propose.
 */
package com.dementiahelper.ingest;
