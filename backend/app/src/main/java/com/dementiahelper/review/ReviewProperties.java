package com.dementiahelper.review;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Review settings.
 *
 * @param freshness how long a listing stays live after it was last verified
 * @param reports   limits on anonymous problem reports
 */
@ConfigurationProperties("dementiahelper.review")
record ReviewProperties(@DefaultValue Freshness freshness, @DefaultValue Reports reports) {

    /**
     * Freshness windows by listing type. These are defaults to confirm with Zach (CLAUDE.md): ask before changing
     * them. Types without a window here (providers, facilities, trials) are never swept: they come from official
     * syncs and go stale when their sync fails (the ingest module will own that).
     *
     * @param supportGroups support groups: 90 days
     * @param helplines     helplines: 180 days
     * @param programs      programs: 180 days
     * @param organizations organizations: 365 days
     * @param sweepEnabled  run the sweep on a schedule (tests call it directly)
     * @param sweepCron     when the sweep runs, in America/New_York
     */
    record Freshness(
            @DefaultValue("90d") Duration supportGroups,
            @DefaultValue("180d") Duration helplines,
            @DefaultValue("180d") Duration programs,
            @DefaultValue("365d") Duration organizations,
            @DefaultValue("true") boolean sweepEnabled,
            @DefaultValue("0 30 3 * * *") String sweepCron) {
    }

    /**
     * "Report a problem" limits. Counted in memory per app instance, by a salted hash of the client address that is
     * never stored or logged.
     *
     * @param perClient how many reports one address may send per window
     * @param perListing how many reports one listing may get per window, so a flood on one listing can't use up
     *                  anyone else's reports
     * @param total     backstop only: how many reports everyone together may send per window. Hitting it logs one
     *                  ERROR per window, so it alerts instead of silently refusing
     * @param window    the counting window
     */
    record Reports(
            @DefaultValue("5") int perClient,
            @DefaultValue("20") int perListing,
            @DefaultValue("1000") int total,
            @DefaultValue("1h") Duration window) {
    }
}
