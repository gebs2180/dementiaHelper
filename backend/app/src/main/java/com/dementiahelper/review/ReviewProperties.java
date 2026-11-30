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
     * them. Types without a window here (organizations, providers, facilities, trials) are never swept: API data's
     * freshness is its last successful sync.
     *
     * @param supportGroups support groups: 90 days
     * @param helplines     helplines: 180 days
     * @param programs      programs: 180 days
     * @param sweepEnabled  run the sweep on a schedule (tests call it directly)
     * @param sweepCron     when the sweep runs, in America/New_York
     */
    record Freshness(
            @DefaultValue("90d") Duration supportGroups,
            @DefaultValue("180d") Duration helplines,
            @DefaultValue("180d") Duration programs,
            @DefaultValue("true") boolean sweepEnabled,
            @DefaultValue("0 30 3 * * *") String sweepCron) {
    }

    /**
     * "Report a problem" limits. Counted in memory per app instance, by a salted hash of the client address that is
     * never stored or logged.
     *
     * @param perClient how many reports one address may send per window
     * @param total     how many reports everyone together may send per window, so a flood from many addresses can't
     *                  bury the queue
     * @param window    the counting window
     */
    record Reports(
            @DefaultValue("5") int perClient,
            @DefaultValue("200") int total,
            @DefaultValue("1h") Duration window) {
    }
}
