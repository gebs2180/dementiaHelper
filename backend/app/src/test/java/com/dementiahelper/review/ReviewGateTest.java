package com.dementiahelper.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dementiahelper.TestApi;
import com.dementiahelper.TestListings;
import com.dementiahelper.TestcontainersConfiguration;
import com.dementiahelper.directory.Directory;
import com.dementiahelper.directory.ResourceInput;
import com.dementiahelper.directory.ResourceView;
import com.dementiahelper.identity.SecurityProperties;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Nothing a reviewer or a source proposes reaches families until a different person approves it. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class ReviewGateTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SecurityProperties security;

    @Autowired
    private JsonMapper json;

    @Autowired
    private ProposedChanges changes;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private Directory directory;

    private TestApi api;
    private JwtRequestPostProcessor reviewerA;
    private JwtRequestPostProcessor reviewerB;

    @BeforeEach
    void setUp() {
        api = new TestApi(mvc, security);
        reviewerA = api.user("auth0|reviewer-a", List.of("REVIEWER"));
        reviewerB = api.user("auth0|reviewer-b", List.of("REVIEWER"));
    }

    private ResultActions postJson(String url, Object body, JwtRequestPostProcessor who) throws Exception {
        return mvc.perform(post(url).with(who).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private Map<String, Object> proposal(String kind, UUID resourceId, ResourceInput resource) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", kind);
        m.put("resourceId", resourceId);
        m.put("resource", resource);
        m.put("note", "Test note");
        return m;
    }

    private void notPublic(UUID id) throws Exception {
        mvc.perform(get("/api/public/resources/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void aProposedListingIsHiddenUntilAnotherReviewerApprovesIt() throws Exception {
        String name = "Test Support Group " + UUID.randomUUID();
        JsonNode proposed = body(postJson("/api/review/proposals",
                proposal("CREATE", null, TestListings.supportGroup(name, "columbus-oh")), reviewerA)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.proposal.status").value("PENDING"))
                .andExpect(jsonPath("$.current").doesNotExist()));
        String proposalId = proposed.at("/proposal/id").asString();

        // Pending: not in the directory at all, and nothing with that name is searchable.
        assertThat(directory.list(null, name, 10)).isEmpty();
        assertThat(mvc.perform(get("/api/public/resources").param("category", "support_group"))
                .andReturn().getResponse().getContentAsString()).doesNotContain(name);

        // The proposer can't approve their own change.
        postJson("/api/review/proposals/" + proposalId + "/approve", Map.of(), reviewerA)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("OWN_PROPOSAL"));
        assertThat(directory.list(null, name, 10)).isEmpty();

        JsonNode approved = body(postJson("/api/review/proposals/" + proposalId + "/approve", Map.of("note", "Checked"), reviewerB)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposal.status").value("APPROVED"))
                .andExpect(jsonPath("$.proposal.reviewedAt").exists())
                .andExpect(jsonPath("$.proposal.reviewNote").value("Checked")));
        String resourceId = approved.at("/proposal/resourceId").asString();

        mvc.perform(get("/api/public/resources/" + resourceId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(name))
                .andExpect(jsonPath("$.source.code").value("hand"))
                .andExpect(jsonPath("$.lastVerifiedAt").exists());

        // Decided once: a second approval is refused.
        postJson("/api/review/proposals/" + proposalId + "/approve", Map.of(), api.admin())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_PENDING"));
    }

    @Test
    void aRejectedProposalNeverShows() throws Exception {
        String name = "Test Support Group " + UUID.randomUUID();
        String proposalId = body(postJson("/api/review/proposals",
                proposal("CREATE", null, TestListings.supportGroup(name, "columbus-oh")), reviewerA)
                .andExpect(status().isCreated())).at("/proposal/id").asString();

        postJson("/api/review/proposals/" + proposalId + "/reject", Map.of("note", "Duplicate"), reviewerB)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposal.status").value("REJECTED"));

        assertThat(directory.list(null, name, 10)).isEmpty();
        postJson("/api/review/proposals/" + proposalId + "/approve", Map.of(), reviewerB)
                .andExpect(status().isConflict());
        assertThat(directory.list(null, name, 10)).isEmpty();
    }

    @Test
    void anEditWaitsForReviewAndIsRefusedIfTheListingChangedMeanwhile() throws Exception {
        ResourceView live = directory.createLive(Directory.HAND_SOURCE, UUID.randomUUID().toString(),
                TestListings.helpline("Test Helpline " + UUID.randomUUID()), null);

        JsonNode review = body(postJson("/api/review/proposals",
                proposal("UPDATE", live.id(), TestListings.with(live.resource(), "Changed summary")), reviewerA)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.changedFields[0]").value("summary"))
                .andExpect(jsonPath("$.changedFields.length()").value(1)));
        String proposalId = review.at("/proposal/id").asString();

        // One pending change per listing.
        postJson("/api/review/proposals", proposal("RETIRE", live.id(), null), reviewerB)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_PENDING"));

        // Still the old text in public.
        mvc.perform(get("/api/public/resources/" + live.id())).andExpect(jsonPath("$.summary").value("A fake helpline for tests."));

        // The admin edits the listing meanwhile; approving against the old version is refused and changes nothing.
        directory.update(live.id(), live.version(), TestListings.with(live.resource(), "Admin edit"), false, null);
        postJson("/api/review/proposals/" + proposalId + "/approve", Map.of("resourceVersion", live.version()), reviewerB)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
        mvc.perform(get("/api/review/proposals/" + proposalId).with(reviewerB))
                .andExpect(jsonPath("$.proposal.status").value("PENDING"))
                .andExpect(jsonPath("$.listingChangedSinceProposed").value(true));
        mvc.perform(get("/api/public/resources/" + live.id())).andExpect(jsonPath("$.summary").value("Admin edit"));

        // Approved against the version the reviewer saw: live, and counts as verified.
        long current = directory.get(live.id()).version();
        postJson("/api/review/proposals/" + proposalId + "/approve", Map.of("resourceVersion", current), reviewerB)
                .andExpect(status().isOk());
        ResourceView after = directory.get(live.id());
        assertThat(after.resource().summary()).isEqualTo("Changed summary");
        assertThat(after.lastVerifiedAt()).isAfter(live.lastVerifiedAt());
    }

    @Test
    void aRetirementTakesTheListingDownOnlyWhenApproved() throws Exception {
        ResourceView live = directory.createLive(Directory.HAND_SOURCE, UUID.randomUUID().toString(),
                TestListings.helpline("Test Helpline " + UUID.randomUUID()), null);
        String proposalId = body(postJson("/api/review/proposals", proposal("RETIRE", live.id(), null), reviewerA)
                .andExpect(status().isCreated())).at("/proposal/id").asString();
        mvc.perform(get("/api/public/resources/" + live.id())).andExpect(status().isOk());

        postJson("/api/review/proposals/" + proposalId + "/approve", Map.of("resourceVersion", live.version()), reviewerB)
                .andExpect(status().isOk());
        notPublic(live.id());
    }

    @Test
    void aChangeFromASourceWaitsForAReviewer() throws Exception {
        String name = "Test Program " + UUID.randomUUID();
        ResourceInput input = TestListings.helpline(name);
        ProposedChanges.Proposal p = changes.proposeFromSource(ProposedChanges.Kind.CREATE, null, Directory.HAND_SOURCE,
                "test-" + UUID.randomUUID(), null, input, "test-model");
        assertThat(p.status()).isEqualTo(ProposedChanges.Status.PENDING);
        assertThat(directory.list(null, name, 10)).isEmpty();

        mvc.perform(get("/api/review/proposals").with(reviewerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.proposal.id == '" + p.id() + "')].proposal.extractedBy").value("test-model"));

        postJson("/api/review/proposals/" + p.id() + "/approve", Map.of(), reviewerA).andExpect(status().isOk());
        assertThat(directory.list(null, name, 10)).hasSize(1);

        // The record has a listing now: a second CREATE for it is refused up front, not stuck at approval.
        assertThatThrownBy(() -> changes.proposeFromSource(ProposedChanges.Kind.CREATE,
                        null, Directory.HAND_SOURCE, p.sourceId(), null, input, "test-model"))
                .hasMessageContaining("already has a listing");
    }

    @Test
    void aListingThatNoLongerPassesTheRulesCanStillBeProposedForRetirement() throws Exception {
        ResourceView live = directory.createLive(Directory.HAND_SOURCE, UUID.randomUUID().toString(),
                TestListings.helpline("Test Helpline " + UUID.randomUUID()), null);
        // A row from before a rule existed: ALL with a specific type.
        jdbc.sql("update resource set dementia_types = '{ALL,FTD}' where id = :id").param("id", live.id()).update();

        postJson("/api/review/proposals", proposal("RETIRE", live.id(), null), reviewerA).andExpect(status().isCreated());
    }

    @Test
    void anInvalidProposalIsRefused() throws Exception {
        ResourceInput bad = new ResourceInput(null, "", null, List.of(), null, List.of(), null, null, null, null, null,
                null, null, null, "not a web address", null, null, null, null, null);
        postJson("/api/review/proposals", proposal("CREATE", null, bad), reviewerA).andExpect(status().isBadRequest());
        ResourceInput unknownCategory = new ResourceInput(com.dementiahelper.directory.ResourceType.HELPLINE,
                "Test Helpline", null, List.of("not_a_category"), null, List.of(com.dementiahelper.directory.Format.PHONE),
                null, null, null, null, null, null, null, null, null, null, null, null, null, null);
        postJson("/api/review/proposals", proposal("CREATE", null, unknownCategory), reviewerA)
                .andExpect(status().isBadRequest());
    }
}
