package com.dementiahelper.ingest;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Loads the seed list into the review queue (/api/admin/**, ADMIN). Nothing goes live until a reviewer approves it. */
@RestController
class SeedImportController {

    private final SeedImport seedImport;

    SeedImportController(SeedImport seedImport) {
        this.seedImport = seedImport;
    }

    /**
     * Proposes each verified or changed row of the seed CSV (sent as the request body, at most 1 MB). Safe to send
     * again: rows already waiting, listed or rejected unchanged are not proposed twice. With {@code dryRun} it only
     * reports what it would do.
     */
    @PostMapping(path = "/api/admin/ingest/seed-import",
            consumes = {"text/csv", MediaType.TEXT_PLAIN_VALUE})
    SeedImport.Result importSeed(@RequestBody String csv, @RequestParam(defaultValue = "false") boolean dryRun) {
        return seedImport.run(csv, dryRun);
    }
}
