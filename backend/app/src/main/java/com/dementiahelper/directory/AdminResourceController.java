package com.dementiahelper.directory;

import com.dementiahelper.identity.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin entry (ADMIN with MFA, enforced on /api/admin/** by SecurityConfig). Hand entries by the admin go live
 * directly (docs/architecture.md); reviewers propose changes through the review queue instead.
 */
@RestController
class AdminResourceController {

    /**
     * @param version  the listing's version when it was loaded; a listing changed since is refused (409)
     * @param verified the admin also checked the details are right: last-verified moves to now
     */
    record UpdateRequest(long version, boolean verified, @NotNull @Valid ResourceInput resource) {
    }

    /** @param version the listing's version when it was loaded */
    record RetireRequest(long version) {
    }

    private final Directory directory;
    private final CurrentUser currentUser;

    AdminResourceController(Directory directory, CurrentUser currentUser) {
        this.directory = directory;
        this.currentUser = currentUser;
    }

    @PostMapping("/api/admin/resources")
    @ResponseStatus(HttpStatus.CREATED)
    ResourceView createResource(@RequestBody @Valid ResourceInput resource) {
        return directory.createLive(Directory.HAND_SOURCE, UUID.randomUUID().toString(), resource, currentUser.id());
    }

    @PutMapping("/api/admin/resources/{id}")
    ResourceView updateResource(@PathVariable UUID id, @RequestBody @Valid UpdateRequest request) {
        return directory.update(id, request.version(), request.resource(), request.verified(), currentUser.id());
    }

    @PostMapping("/api/admin/resources/{id}/retire")
    ResourceView retireResource(@PathVariable UUID id, @RequestBody RetireRequest request) {
        return directory.retire(id, request.version());
    }
}
