package com.dementiahelper.directory;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A listing as families see it. Every listing carries its source and last-verified date (CLAUDE.md,
 * non-negotiables). {@code ownership} and {@code disclosure} are returned as data; how for-profit listings are shown
 * is not decided yet (CLAUDE.md, "Listing policy for for-profit providers"), so the API applies no rule to them.
 *
 * @param mayBeOutOfDate past its freshness window and waiting to be re-verified
 * @param distanceMiles  from the place searched from; null without one, or when the listing has no location
 */
public record Listing(
        UUID id,
        ResourceType type,
        String name,
        String summary,
        List<Category> categories,
        List<DementiaType> dementiaTypes,
        List<Format> formats,
        String market,
        String county,
        ResourceInput.Point location,
        String addressLine,
        String city,
        String region,
        String postalCode,
        String phone,
        String website,
        String email,
        String hours,
        Ownership ownership,
        String disclosure,
        Source source,
        Instant lastVerifiedAt,
        boolean mayBeOutOfDate,
        Double distanceMiles) {

    /**
     * Where the listing came from.
     *
     * @param name      shown on the listing, e.g. "ClinicalTrials.gov"
     * @param recordUrl the page or record this listing came from, when there is one
     */
    public record Source(String code, String name, String recordUrl) {
    }
}
