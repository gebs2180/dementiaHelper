/**
 * Pulls from sources: official APIs sync automatically after validation; crawled or LLM-extracted changes become
 * proposed changes for review. Sync runs are queued in Postgres. Empty until Phase 1.
 */
package com.dementiahelper.ingest;
