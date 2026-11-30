package com.dementiahelper.ingest;

import com.dementiahelper.api.ApiException;
import com.dementiahelper.directory.Directory;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(IngestProperties.class)
class IngestConfig {

    @Bean
    SourceClient sourceClient(IngestProperties properties, JsonMapper json) {
        requireApi("clinical-trials", properties.clinicalTrials());
        requireApi("npi", properties.npi());
        requireApi("cms", properties.cms());
        return new SourceClient(properties, json);
    }

    @Bean
    ClinicalTrialsAdapter clinicalTrialsAdapter(SourceClient client, IngestProperties properties, Directory directory) {
        return new ClinicalTrialsAdapter(client, properties, directory);
    }

    @Bean
    NpiAdapter npiAdapter(SourceClient client, IngestProperties properties, Directory directory) {
        return new NpiAdapter(client, properties, directory);
    }

    @Bean
    CmsAdapter cmsNursingHomes(SourceClient client, IngestProperties properties, Directory directory) {
        return new CmsAdapter(CmsAdapter.Dataset.NURSING_HOMES, client, properties, directory);
    }

    @Bean
    CmsAdapter cmsHomeHealth(SourceClient client, IngestProperties properties, Directory directory) {
        return new CmsAdapter(CmsAdapter.Dataset.HOME_HEALTH, client, properties, directory);
    }

    @Bean
    CmsAdapter cmsHospice(SourceClient client, IngestProperties properties, Directory directory) {
        return new CmsAdapter(CmsAdapter.Dataset.HOSPICE, client, properties, directory);
    }

    /** Fails startup with the missing key instead of a NullPointerException at the first sync. */
    private static void requireApi(String name, IngestProperties.Api api) {
        String prefix = "dementiahelper.ingest." + name;
        if (api == null || api.baseUrl() == null || api.minInterval() == null || api.maxAge() == null
                || api.cron() == null || api.cron().isBlank()) {
            throw new IllegalStateException(prefix + ".base-url, .min-interval, .max-age and .cron must all be set");
        }
    }

    /**
     * Queues syncs on their schedules, runs what is queued and checks freshness. Queueing goes through Postgres, so
     * with two instances each run is queued once ({@code ALREADY_QUEUED} is expected) and claimed by one worker.
     */
    @Configuration(proxyBeanMethods = false)
    @EnableScheduling
    @ConditionalOnBooleanProperty(name = "dementiahelper.ingest.jobs-enabled", matchIfMissing = true)
    static class Jobs {

        private static final Logger log = LoggerFactory.getLogger(Jobs.class);

        private final SyncRuns runs;
        private final SyncWorker worker;

        Jobs(SyncRuns runs, SyncWorker worker) {
            this.runs = runs;
            this.worker = worker;
        }

        @Scheduled(cron = "${dementiahelper.ingest.clinical-trials.cron}", zone = "America/New_York")
        void clinicalTrials() {
            queue(ClinicalTrialsAdapter.SOURCE);
        }

        @Scheduled(cron = "${dementiahelper.ingest.npi.cron}", zone = "America/New_York")
        void npi() {
            queue(NpiAdapter.SOURCE);
        }

        @Scheduled(cron = "${dementiahelper.ingest.cms.cron}", zone = "America/New_York")
        void cms() {
            for (CmsAdapter.Dataset d : CmsAdapter.Dataset.values()) {
                queue(d.source);
            }
        }

        @Scheduled(fixedDelayString = "${dementiahelper.ingest.poll-interval:PT1M}", initialDelayString = "PT30S")
        void work() {
            try {
                worker.runQueued();
            } catch (RuntimeException e) {
                log.error("Sync worker failed", e);
            }
        }

        @Scheduled(cron = "${dementiahelper.ingest.stale-check-cron:0 15 * * * *}", zone = "America/New_York")
        void staleCheck() {
            try {
                worker.checkStale();
            } catch (RuntimeException e) {
                log.error("Stale check failed", e);
            }
        }

        private void queue(String source) {
            try {
                runs.queue(source, Instant.now());
            } catch (ApiException e) {
                log.info("Sync of {} not queued: {}", source, e.getReason());
            } catch (RuntimeException e) {
                log.error("Queueing a sync of {} failed", source, e);
            }
        }
    }
}
