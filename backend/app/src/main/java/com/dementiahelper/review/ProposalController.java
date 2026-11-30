package com.dementiahelper.review;

import com.dementiahelper.directory.ResourceInput;
import com.dementiahelper.identity.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The review queue for reviewers and admins (/api/review/**, REVIEWER or ADMIN). */
@RestController
class ProposalController {

    /**
     * @param kind       CREATE, UPDATE or RETIRE
     * @param resourceId the listing to change; empty for CREATE
     * @param resource   the whole listing as it should be; empty for RETIRE
     * @param note       why, for the reviewer
     */
    record ProposeRequest(@NotNull ProposedChanges.Kind kind, UUID resourceId, @Valid ResourceInput resource,
                          @Size(max = 1000) String note) {
    }

    /**
     * @param resourceVersion the listing's version you reviewed (from {@code current.version}); required except for
     *                        CREATE
     */
    record ApproveRequest(Long resourceVersion, @Size(max = 1000) String note) {
    }

    record RejectRequest(@Size(max = 1000) String note) {
    }

    private final ProposedChanges changes;
    private final CurrentUser currentUser;

    ProposalController(ProposedChanges changes, CurrentUser currentUser) {
        this.changes = changes;
        this.currentUser = currentUser;
    }

    @PostMapping("/api/review/proposals")
    @ResponseStatus(HttpStatus.CREATED)
    ProposedChanges.Review propose(@RequestBody @Valid ProposeRequest request) {
        ProposedChanges.Proposal p = changes.proposeByPerson(request.kind(), request.resourceId(), request.resource(),
                request.note(), currentUser.id());
        return changes.get(p.id());
    }

    @GetMapping("/api/review/proposals")
    List<ProposedChanges.Review> listProposals(@RequestParam(required = false) ProposedChanges.Status status,
                                      @RequestParam(defaultValue = "100") int limit) {
        return changes.list(status, limit);
    }

    @GetMapping("/api/review/proposals/{id}")
    ProposedChanges.Review getProposal(@PathVariable UUID id) {
        return changes.get(id);
    }

    @PostMapping("/api/review/proposals/{id}/approve")
    ProposedChanges.Review approve(@PathVariable UUID id, @RequestBody @Valid ApproveRequest request) {
        return changes.approve(id, request.resourceVersion(), request.note(), currentUser.id());
    }

    @PostMapping("/api/review/proposals/{id}/reject")
    ProposedChanges.Review reject(@PathVariable UUID id, @RequestBody @Valid RejectRequest request) {
        return changes.reject(id, request.note(), currentUser.id());
    }
}
