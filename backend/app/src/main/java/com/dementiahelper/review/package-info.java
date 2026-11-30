/**
 * Review: the queue of proposed changes (nothing from a reviewer, crawler or LLM goes live until a different person
 * approves it), the nightly freshness sweep that marks listings stale, and "Report a problem" with its reviewer
 * queue. Changes reach listings only through {@link com.dementiahelper.directory.Directory}. Other modules (later
 * ingest) use {@link com.dementiahelper.review.ProposedChanges}.
 */
package com.dementiahelper.review;
