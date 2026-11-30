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
import com.dementiahelper.directory.ResourceView;
import com.dementiahelper.identity.SecurityProperties;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class ProblemReportTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private Directory directory;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private SecurityProperties security;

    private ResultActions report(UUID id, String address, String body) throws Exception {
        return mvc.perform(post("/api/public/resources/" + id + "/reports")
                .with(request -> {
                    request.setRemoteAddr(address);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResourceView listing() {
        return directory.createLive(Directory.HAND_SOURCE, UUID.randomUUID().toString(),
                TestListings.helpline("Test Helpline " + UUID.randomUUID()), null);
    }

    @Test
    void anyoneCanReportAndAReviewerResolvesIt() throws Exception {
        ResourceView r = listing();
        report(r.id(), "192.0.2.10", "{\"reason\":\"WRONG_PHONE\",\"details\":\"The number rings a fax machine.\"}")
                .andExpect(status().isNoContent());

        // Nothing about the reporter is kept.
        assertThat(jdbc.sql("select column_name from information_schema.columns where table_name = 'problem_report'")
                .query(String.class).list())
                .containsExactlyInAnyOrder("id", "resource_id", "reason", "details", "status", "created_at",
                        "resolved_by", "resolved_at", "resolution_note");
        UUID reportId = jdbc.sql("select id from problem_report where resource_id = :id").param("id", r.id())
                .query(UUID.class).single();

        var reviewer = new TestApi(mvc, security).user("auth0|reviewer-a", List.of("REVIEWER"));
        mvc.perform(get("/api/review/reports").with(reviewer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + reportId + "')].resourceName").value(r.resource().name()));

        String resolve = "{\"status\":\"CONFIRMED\",\"note\":\"Fixed the number\"}";
        mvc.perform(post("/api/review/reports/" + reportId + "/resolve").with(reviewer)
                        .contentType(MediaType.APPLICATION_JSON).content(resolve))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.resolvedBy").exists());
        mvc.perform(post("/api/review/reports/" + reportId + "/resolve").with(reviewer)
                        .contentType(MediaType.APPLICATION_JSON).content(resolve))
                .andExpect(status().isConflict());
    }

    @Test
    void reportsOnUnknownOrHiddenListingsAndBadInputAreRefused() throws Exception {
        report(UUID.randomUUID(), "192.0.2.20", "{\"reason\":\"CLOSED\"}").andExpect(status().isNotFound());
        ResourceView r = listing();
        directory.retire(r.id(), r.version());
        report(r.id(), "192.0.2.20", "{\"reason\":\"CLOSED\"}").andExpect(status().isNotFound());
        ResourceView live = listing();
        report(live.id(), "192.0.2.20", "{\"reason\":\"NOT_A_REASON\"}").andExpect(status().isBadRequest());
        report(live.id(), "192.0.2.20", "{\"reason\":\"OTHER\",\"details\":\"" + "x".repeat(1001) + "\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void oneAddressIsLimitedAndOthersAreNot() throws Exception {
        ResourceView r = listing();
        for (int i = 0; i < 5; i++) {
            report(r.id(), "198.51.100.7", "{\"reason\":\"OTHER\"}").andExpect(status().isNoContent());
        }
        report(r.id(), "198.51.100.7", "{\"reason\":\"OTHER\"}")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        report(r.id(), "198.51.100.8", "{\"reason\":\"OTHER\"}").andExpect(status().isNoContent());
        assertThat(jdbc.sql("select count(*) from problem_report where resource_id = :id").param("id", r.id())
                .query(Integer.class).single()).isEqualTo(6);
    }
}
