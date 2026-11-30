package com.dementiahelper.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dementiahelper.TestApi;
import com.dementiahelper.TestListings;
import com.dementiahelper.TestcontainersConfiguration;
import com.dementiahelper.directory.Directory;
import com.dementiahelper.directory.DementiaType;
import com.dementiahelper.directory.Format;
import com.dementiahelper.directory.ResourceInput;
import com.dementiahelper.directory.ResourceStatus;
import com.dementiahelper.directory.ResourceType;
import com.dementiahelper.directory.ResourceView;
import com.dementiahelper.identity.SecurityProperties;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class FreshnessSweepTest {

    @Autowired
    private FreshnessSweep sweep;

    @Autowired
    private Directory directory;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SecurityProperties security;

    private final Instant now = Instant.now();

    private UUID verifiedDaysAgo(ResourceInput input, int days) {
        ResourceView r = directory.createLive(Directory.HAND_SOURCE, UUID.randomUUID().toString(), input, null);
        jdbc.sql("update resource set last_verified_at = :at where id = :id")
                .param("at", Timestamp.from(now.minus(Duration.ofDays(days)))).param("id", r.id()).update();
        return r.id();
    }

    private static ResourceInput organization(String name, ResourceType type) {
        return TestListings.place(type, name, "care_consultation", List.of(DementiaType.ALL), List.of(Format.PHONE),
                null, null, null, null, null);
    }

    private ResourceStatus statusOf(UUID id) {
        return directory.get(id).status();
    }

    @Test
    void usesTheDefaultWindows() {
        assertThat(sweep.windows()).containsExactly(
                java.util.Map.entry(ResourceType.SUPPORT_GROUP, Duration.ofDays(90)),
                java.util.Map.entry(ResourceType.HELPLINE, Duration.ofDays(180)),
                java.util.Map.entry(ResourceType.PROGRAM, Duration.ofDays(180)),
                java.util.Map.entry(ResourceType.ORGANIZATION, Duration.ofDays(365)));
    }

    @Test
    void marksListingsStalePastTheirWindowOnly() {
        UUID oldGroup = verifiedDaysAgo(TestListings.supportGroup("Test Support Group old", "columbus-oh"), 91);
        UUID recentGroup = verifiedDaysAgo(TestListings.supportGroup("Test Support Group recent", "columbus-oh"), 89);
        UUID oldHelpline = verifiedDaysAgo(TestListings.helpline("Test Helpline old"), 181);
        UUID recentHelpline = verifiedDaysAgo(TestListings.helpline("Test Helpline recent"), 179);
        UUID oldOrganization = verifiedDaysAgo(organization("Test Organization old", ResourceType.ORGANIZATION), 366);
        UUID recentOrganization = verifiedDaysAgo(organization("Test Organization recent", ResourceType.ORGANIZATION), 364);
        UUID oldProvider = verifiedDaysAgo(organization("Test Provider old", ResourceType.PROVIDER), 2000);
        long versionBefore = directory.get(oldGroup).version();

        assertThat(sweep.sweep(now)).isGreaterThanOrEqualTo(3);

        assertThat(statusOf(oldGroup)).isEqualTo(ResourceStatus.STALE);
        assertThat(statusOf(recentGroup)).isEqualTo(ResourceStatus.LIVE);
        assertThat(statusOf(oldHelpline)).isEqualTo(ResourceStatus.STALE);
        assertThat(statusOf(recentHelpline)).isEqualTo(ResourceStatus.LIVE);
        assertThat(statusOf(oldOrganization)).isEqualTo(ResourceStatus.STALE);
        assertThat(statusOf(recentOrganization)).isEqualTo(ResourceStatus.LIVE);
        // Providers, facilities and trials have no timer: official syncs own their freshness.
        assertThat(statusOf(oldProvider)).isEqualTo(ResourceStatus.LIVE);
        // Going stale doesn't count as an edit: an open edit form still saves.
        assertThat(directory.get(oldGroup).version()).isEqualTo(versionBefore);
    }

    @Test
    void aStaleListingStillShowsWithANoteAndReverifyingMakesItLive() throws Exception {
        UUID id = verifiedDaysAgo(TestListings.helpline("Test Helpline " + UUID.randomUUID()), 200);
        sweep.sweep(now);
        assertThat(statusOf(id)).isEqualTo(ResourceStatus.STALE);

        mvc.perform(get("/api/public/resources/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mayBeOutOfDate").value(true));
        TestApi api = new TestApi(mvc, security);
        mvc.perform(get("/api/review/resources").param("status", "STALE").with(api.user("auth0|reviewer-a", List.of("REVIEWER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + id + "')]").exists());

        mvc.perform(post("/api/review/resources/" + id + "/verify").with(api.user("auth0|reviewer-a", List.of("REVIEWER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LIVE"));
        ResourceView after = directory.get(id);
        assertThat(after.lastVerifiedAt()).isAfter(now.minusSeconds(60));
        assertThat(after.lastVerifiedBy()).isNotNull();
        mvc.perform(get("/api/public/resources/" + id)).andExpect(jsonPath("$.mayBeOutOfDate").value(false));
    }
}
