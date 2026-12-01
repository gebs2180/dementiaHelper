package com.dementiahelper.ingest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * One-off import on startup, for local use: start the app with {@code dementiahelper.seed-import.file} set to the seed
 * CSV and it loads it into the review queue and logs what it did. Unset (the default, and always in prod), it does
 * nothing; there the admin endpoint is the way in.
 */
@Component
@ConditionalOnProperty("dementiahelper.seed-import.file")
class SeedImportRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedImportRunner.class);

    private final SeedImport seedImport;
    private final Path file;

    SeedImportRunner(SeedImport seedImport, @Value("${dementiahelper.seed-import.file}") Path file) {
        this.seedImport = seedImport;
        this.file = file;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        SeedImport.Result result = seedImport.run(Files.readString(file, StandardCharsets.UTF_8), false);
        result.skipped().forEach(s -> log.info("Seed import skipped line {} ({}): {}", s.line(), s.name(), s.reason()));
    }
}
