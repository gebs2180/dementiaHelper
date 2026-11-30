package com.dementiahelper.directory;

import java.time.Instant;
import java.util.UUID;

/**
 * A listing as admins and reviewers see it, in any status, with what they need to edit it safely ({@code version}).
 * Families see {@link Listing} instead.
 *
 * @param version        send it back with an edit or an approval; a listing changed since is refused (409)
 * @param lastVerifiedBy the admin or reviewer who last confirmed it; null for sources and older rows
 */
public record ResourceView(
        UUID id,
        String source,
        String sourceName,
        String sourceId,
        ResourceStatus status,
        long version,
        Instant lastVerifiedAt,
        UUID lastVerifiedBy,
        Instant createdAt,
        Instant updatedAt,
        ResourceInput resource) {
}
