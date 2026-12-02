package com.dementiahelper.directory;

import com.dementiahelper.identity.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * "Good places to start" for admins (ADMIN with MFA, enforced on /api/admin/** by SecurityConfig): up to three per
 * topic, each with a reason families see. See {@link Highlights} for the rules.
 */
@RestController
class AdminHighlightController {

    /**
     * @param highlights the category's highlights in the order families will see them; replaces what is there, so this
     *                   also reorders and removes. At most 3; empty removes them all
     */
    record SetRequest(@NotNull List<Highlights.Choice> highlights) {
    }

    private final Highlights highlights;
    private final CurrentUser currentUser;

    AdminHighlightController(Highlights highlights, CurrentUser currentUser) {
        this.highlights = highlights;
        this.currentUser = currentUser;
    }

    /** Every topic (category) with its highlights, in the order families see the topics. */
    @GetMapping("/api/admin/highlights")
    List<Highlights.CategoryHighlights> allHighlights() {
        return highlights.all();
    }

    @GetMapping("/api/admin/highlights/{category}")
    Highlights.CategoryHighlights categoryHighlights(@PathVariable String category) {
        return highlights.get(category);
    }

    @PutMapping("/api/admin/highlights/{category}")
    Highlights.CategoryHighlights setHighlights(@PathVariable String category, @RequestBody @Valid SetRequest request) {
        return highlights.set(category, request.highlights(), currentUser.id());
    }

    @DeleteMapping("/api/admin/highlights/{category}/{resourceId}")
    Highlights.CategoryHighlights removeHighlight(@PathVariable String category, @PathVariable UUID resourceId) {
        return highlights.remove(category, resourceId, currentUser.id());
    }
}
