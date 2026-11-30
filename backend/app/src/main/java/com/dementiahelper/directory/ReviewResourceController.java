package com.dementiahelper.directory;

import com.dementiahelper.identity.CurrentUser;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Listings as reviewers and admins see them (REVIEWER or ADMIN, enforced on /api/review/** by SecurityConfig), in
 * any status, and the re-verify action. {@code ?status=STALE} is the re-verify queue, oldest first.
 */
@RestController
class ReviewResourceController {

    private final Directory directory;
    private final CurrentUser currentUser;

    ReviewResourceController(Directory directory, CurrentUser currentUser) {
        this.directory = directory;
        this.currentUser = currentUser;
    }

    @GetMapping("/api/review/resources")
    List<ResourceView> reviewResources(@RequestParam(required = false) ResourceStatus status,
                            @RequestParam(required = false) String name,
                            @RequestParam(defaultValue = "100") int limit) {
        return directory.list(status, name, limit);
    }

    @GetMapping("/api/review/resources/{id}")
    ResourceView reviewResource(@PathVariable UUID id) {
        return directory.get(id);
    }

    /** Someone checked the listing (called the number, read the page) and it is still right. */
    @PostMapping("/api/review/resources/{id}/verify")
    ResourceView verify(@PathVariable UUID id) {
        return directory.verify(id, currentUser.id());
    }
}
