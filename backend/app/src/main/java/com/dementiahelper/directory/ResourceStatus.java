package com.dementiahelper.directory;

/**
 * DRAFT is never shown. LIVE is shown. STALE is past its freshness window: still shown, marked "may be out of date",
 * and waiting for someone to re-verify it. RETIRED is gone for good.
 */
public enum ResourceStatus {
    DRAFT, LIVE, STALE, RETIRED;

    /** Whether families can see a listing in this status. */
    public boolean shown() {
        return this == LIVE || this == STALE;
    }
}
