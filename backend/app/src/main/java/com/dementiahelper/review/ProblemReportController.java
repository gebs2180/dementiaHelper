package com.dementiahelper.review;

import com.dementiahelper.api.ApiException;
import com.dementiahelper.identity.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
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

/**
 * "Report a problem": public and anonymous to send (rate-limited), REVIEWER or ADMIN to resolve. The client address
 * is used only for the in-memory rate limit, behind Caddy with forwarded headers, and is never stored.
 */
@RestController
class ProblemReportController {

    enum Error { RATE_LIMITED }

    /** @param details what's wrong, in the reporter's words; please leave out names and health details */
    record ReportRequest(@NotNull ProblemReports.Reason reason, @Size(max = 1000) String details) {
    }

    record ResolveRequest(@NotNull ProblemReports.Status status, @Size(max = 1000) String note) {
    }

    private final ProblemReports reports;
    private final ReportRateLimiter limiter;
    private final CurrentUser currentUser;

    ProblemReportController(ProblemReports reports, ReportRateLimiter limiter, CurrentUser currentUser) {
        this.reports = reports;
        this.limiter = limiter;
        this.currentUser = currentUser;
    }

    @PostMapping("/api/public/resources/{id}/reports")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reportProblem(@PathVariable UUID id, @RequestBody @Valid ReportRequest request, HttpServletRequest http) {
        if (!limiter.tryAcquire(http.getRemoteAddr(), id)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, Error.RATE_LIMITED,
                    "We've had a lot of reports just now. Please try again in an hour.");
        }
        reports.report(id, request.reason(), request.details());
    }

    @GetMapping("/api/review/reports")
    List<ProblemReports.Report> listReports(@RequestParam(required = false) ProblemReports.Status status,
                                     @RequestParam(defaultValue = "100") int limit) {
        return reports.list(status, limit);
    }

    @PostMapping("/api/review/reports/{id}/resolve")
    ProblemReports.Report resolve(@PathVariable UUID id, @RequestBody @Valid ResolveRequest request) {
        return reports.resolve(id, request.status(), request.note(), currentUser.id());
    }
}
