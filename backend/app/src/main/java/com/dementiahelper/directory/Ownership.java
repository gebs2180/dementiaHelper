package com.dementiahelper.directory;

/**
 * Who runs a resource. Stored and returned as data only: how for-profit listings are shown is an open decision
 * (CLAUDE.md, "Listing policy for for-profit providers"), so nothing in the API hides or labels them by this.
 */
public enum Ownership {
    NONPROFIT, GOVERNMENT, FOR_PROFIT
}
