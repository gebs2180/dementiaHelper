package com.dementiahelper.ingest;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Ingest settings: where the official APIs are, how politely to call them, when they sync and how long their data
 * counts as fresh.
 *
 * @param jobsEnabled    queue syncs on their schedules, run queued syncs and check freshness (tests run them directly)
 * @param userAgent      sent with every request: names the app only, never a person or email
 * @param connectTimeout per request
 * @param readTimeout    per request
 * @param stuckAfter     a run still RUNNING this long after it started is taken to have died and is marked FAILED
 * @param pollInterval   how often a worker looks for a queued run
 * @param staleCheckCron when listings past their source's max age are marked stale, in America/New_York
 * @param counties       the pilot counties providers and facilities are listed for. Defaults to the eight counties
 *                       COAAA serves (docs/research/seed-resources.md); the brief's "Franklin + 8 surrounding" is an
 *                       open question for Zach
 * @param clinicalTrials ClinicalTrials.gov API v2
 * @param npi            NPI Registry API 2.1
 * @param cms            CMS Provider Data Catalog datastore (Care Compare)
 */
@ConfigurationProperties("dementiahelper.ingest")
record IngestProperties(
        @DefaultValue("true") boolean jobsEnabled,
        @DefaultValue("TrailmarkCare/0.1 (+https://trailmarkcare.org)") String userAgent,
        @DefaultValue("10s") Duration connectTimeout,
        @DefaultValue("60s") Duration readTimeout,
        @DefaultValue("2h") Duration stuckAfter,
        @DefaultValue("1m") Duration pollInterval,
        @DefaultValue("0 15 * * * *") String staleCheckCron,
        @DefaultValue({"Delaware", "Fairfield", "Fayette", "Franklin", "Licking", "Madison", "Pickaway", "Union"})
        List<String> counties,
        @DefaultValue Api clinicalTrials,
        @DefaultValue Api npi,
        @DefaultValue Api cms) {

    /**
     * One API.
     *
     * @param baseUrl     its address; tests leave it alone, since they never call the network
     * @param minInterval the least time between two requests to it
     * @param maxAge      a listing from it not confirmed by a successful sync for this long is marked stale
     * @param cron        when a sync is queued, in America/New_York
     */
    record Api(URI baseUrl, Duration minInterval, Duration maxAge, String cron) {
    }
}
