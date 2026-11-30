package com.dementiahelper.review;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ReviewProperties.class)
class ReviewConfig {

    /** Runs the freshness sweep nightly. The update is idempotent, so two instances running it at once is harmless. */
    @Configuration(proxyBeanMethods = false)
    @EnableScheduling
    @ConditionalOnBooleanProperty(name = "dementiahelper.review.freshness.sweep-enabled", matchIfMissing = true)
    static class Jobs {

        private static final Logger log = LoggerFactory.getLogger(Jobs.class);

        private final FreshnessSweep sweep;

        Jobs(FreshnessSweep sweep) {
            this.sweep = sweep;
        }

        @Scheduled(cron = "${dementiahelper.review.freshness.sweep-cron:0 30 3 * * *}", zone = "America/New_York")
        void freshness() {
            try {
                sweep.sweep(Instant.now());
            } catch (RuntimeException e) {
                log.error("Freshness sweep failed", e);
            }
        }
    }
}
