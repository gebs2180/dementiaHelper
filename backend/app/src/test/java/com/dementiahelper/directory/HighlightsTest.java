package com.dementiahelper.directory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dementiahelper.TestApi;
import com.dementiahelper.TestListings;
import com.dementiahelper.TestcontainersConfiguration;
import com.dementiahelper.identity.RoleClaimConverter;
import com.dementiahelper.identity.SecurityProperties;
import java.util.ArrayList;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * "Good places to start": who may set them, the limits, and how they meet the public search's filters. Listings are
 * made up, in a market of their own; the highlights for the two categories used here are cleared before each test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class HighlightsTest {

    private static final String GROUPS = "support_group";
    private static final String CONSULT = "care_consultation";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SecurityProperties security;

    @Autowired
    private JsonMapper json;

    @Autowired
    private Directory directory;

    @Autowired
    private JdbcClient jdbc;

    private TestApi api;
    private final String market = "test-" + UUID.randomUUID().toString().substring(0, 8);

    @BeforeEach
    void setUp() {
        api = new TestApi(mvc, security);
        jdbc.sql("delete from category_highlight where category in ('support_group', 'care_consultation')").update();
    }

    private ResourceView add(ResourceType type, String name, String category, List<DementiaType> types, List<Format> formats,
                             String market, String county) {
        return directory.createLive(Directory.HAND_SOURCE, UUID.randomUUID().toString(),
                TestListings.place(type, name, category, types, formats, market, county, null, Ownership.NONPROFIT, null),
                null);
    }

    private ResourceView org(String name, String category, String county) {
        return add(ResourceType.ORGANIZATION, name, category, List.of(DementiaType.ALL), List.of(Format.IN_PERSON), market,
                county);
    }

    private ResourceView nationalHelpline(String name, String category) {
        return add(ResourceType.HELPLINE, name, category, List.of(DementiaType.ALL), List.of(Format.PHONE), null, null);
    }

    private static Map<String, Object> choice(ResourceView r, String reason) {
        return Map.of("resourceId", r.id().toString(), "reason", reason);
    }

    private MockHttpServletRequestBuilder setRequest(String category, List<Map<String, Object>> highlights) {
        return put("/api/admin/highlights/" + category).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("highlights", highlights)));
    }

    private ResultActions set(String category, List<Map<String, Object>> highlights) throws Exception {
        return mvc.perform(setRequest(category, highlights).with(api.admin()));
    }

    private JsonNode search(String query) throws Exception {
        return json.readTree(mvc.perform(get("/api/public/resources?market=" + market + "&" + query))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private static List<String> highlightNames(JsonNode result) {
        List<String> names = new ArrayList<>();
        result.get("highlights").forEach(h -> names.add(h.get("listing").get("name").asString()));
        return names;
    }

    private JwtRequestPostProcessor adminWithoutMfa() {
        return jwt().jwt(b -> b.subject("auth0|admin-no-mfa-highlights").claim(security.rolesClaim(), List.of("ADMIN"))
                        .claim("amr", List.of("pwd")))
                .authorities(new RoleClaimConverter(security)::convert);
    }

    @Test
    void onlyAnAdminWithMfaCanSetOrRemoveHighlights() throws Exception {
        ResourceView org = org("Test Highlight Org", GROUPS, null);
        var body = List.of(choice(org, "Can connect you to a group that fits."));
        JwtRequestPostProcessor reviewer = api.user("auth0|reviewer-highlights", List.of("REVIEWER"));

        mvc.perform(setRequest(GROUPS, body)).andExpect(status().isUnauthorized());
        mvc.perform(setRequest(GROUPS, body).with(reviewer)).andExpect(status().isForbidden());
        mvc.perform(setRequest(GROUPS, body).with(adminWithoutMfa())).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/highlights").with(reviewer)).andExpect(status().isForbidden());
        set(GROUPS, body).andExpect(status().isOk()).andExpect(jsonPath("$.highlights[0].name").value("Test Highlight Org"));

        String remove = "/api/admin/highlights/" + GROUPS + "/" + org.id();
        mvc.perform(delete(remove).with(reviewer)).andExpect(status().isForbidden());
        mvc.perform(delete(remove).with(adminWithoutMfa())).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/highlights/" + GROUPS).with(api.admin()))
                .andExpect(jsonPath("$.highlights.length()").value(1));
    }

    @Test
    void setReorderAndRemoveKeepPositionsOneToThree() throws Exception {
        ResourceView a = org("Test Org A", GROUPS, null);
        ResourceView b = org("Test Org B", GROUPS, null);
        ResourceView c = nationalHelpline("Test Line C", GROUPS);

        set(GROUPS, List.of(choice(a, "Reason A"), choice(b, "Reason B"), choice(c, "Reason C")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.label").value("Support groups"))
                .andExpect(jsonPath("$.highlights[0].position").value(1))
                .andExpect(jsonPath("$.highlights[2].name").value("Test Line C"))
                .andExpect(jsonPath("$.highlights[2].shown").value(true));

        // Reorder, and the reason is tidied: trimmed, inner spaces collapsed.
        set(GROUPS, List.of(choice(c, "  Reason   C "), choice(a, "Reason A"), choice(b, "Reason B")))
                .andExpect(jsonPath("$.highlights[0].name").value("Test Line C"))
                .andExpect(jsonPath("$.highlights[0].reason").value("Reason C"))
                .andExpect(jsonPath("$.highlights[1].name").value("Test Org A"));

        mvc.perform(delete("/api/admin/highlights/" + GROUPS + "/" + c.id()).with(api.admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.highlights.length()").value(2))
                .andExpect(jsonPath("$.highlights[0].name").value("Test Org A"))
                .andExpect(jsonPath("$.highlights[0].position").value(1))
                .andExpect(jsonPath("$.highlights[1].position").value(2));
        mvc.perform(delete("/api/admin/highlights/" + GROUPS + "/" + c.id()).with(api.admin()))
                .andExpect(status().isNotFound());

        int changes = jdbc.sql("select count(*) from category_highlight_change where category = :c and changed_at > now() - interval '1 minute'")
                .param("c", GROUPS).query(Integer.class).single();
        assertThat(changes).isGreaterThanOrEqualTo(3);

        set(GROUPS, List.of()).andExpect(status().isOk()).andExpect(jsonPath("$.highlights.length()").value(0));
    }

    @Test
    void refusesMoreThanThreeDuplicatesAndBadReasons() throws Exception {
        List<ResourceView> four = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            four.add(org("Test Org " + i, GROUPS, null));
        }
        set(GROUPS, four.stream().map(r -> choice(r, "Helps")).toList())
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TOO_MANY"));
        set(GROUPS, List.of(choice(four.get(0), "One"), choice(four.get(0), "Two")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID"));
        set(GROUPS, List.of(choice(four.get(0), "   ")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID"));
        set(GROUPS, List.of(choice(four.get(0), "x".repeat(Highlights.MAX_REASON + 1))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID"));
        set(GROUPS, List.of(Map.of("reason", "No listing")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID"));
        set("no_such_topic", List.of()).andExpect(status().isNotFound());
        set(GROUPS, List.of(Map.of("resourceId", UUID.randomUUID().toString(), "reason", "Gone")))
                .andExpect(status().isNotFound());

        set(GROUPS, List.of(choice(four.get(0), "x".repeat(Highlights.MAX_REASON)))).andExpect(status().isOk());
    }

    @Test
    void onlyLiveServicesInTheTopicThatPointToOtherHelpQualify() throws Exception {
        ResourceView provider = add(ResourceType.PROVIDER, "Test Provider", GROUPS, List.of(DementiaType.ALL),
                List.of(Format.IN_PERSON), market, null);
        set(GROUPS, List.of(choice(provider, "Best one"))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_ELIGIBLE"));

        ResourceView otherTopic = org("Test Other Topic Org", CONSULT, null);
        set(GROUPS, List.of(choice(otherTopic, "Helps"))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_ELIGIBLE"));

        ResourceView stale = org("Test Stale Org", GROUPS, null);
        jdbc.sql("update resource set status = 'STALE' where id = :id").param("id", stale.id()).update();
        set(GROUPS, List.of(choice(stale, "Helps"))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_ELIGIBLE"));

        ResourceView retired = org("Test Retired Org", GROUPS, null);
        directory.retire(retired.id(), null);
        set(GROUPS, List.of(choice(retired, "Helps"))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_ELIGIBLE"));
    }

    @Test
    void searchShowsHighlightsOnPageOneThatFitTheFilters() throws Exception {
        ResourceView here = org("Test Here Org", GROUPS, "Testcounty");
        ResourceView there = org("Test There Org", GROUPS, "Othercounty");
        ResourceView line = nationalHelpline("Test Phone Line", GROUPS);
        add(ResourceType.SUPPORT_GROUP, "Test Plain Group", GROUPS, List.of(DementiaType.ALL), List.of(Format.IN_PERSON),
                market, "Testcounty");
        set(GROUPS, List.of(choice(there, "Reason there"), choice(line, "Reason line"), choice(here, "Reason here")))
                .andExpect(status().isOk());

        JsonNode all = search("category=" + GROUPS);
        assertThat(highlightNames(all)).containsExactly("Test There Org", "Test Phone Line", "Test Here Org");
        assertThat(all.get("highlights").get(0).get("reason").asString()).isEqualTo("Reason there");
        // Still in the full list, in its usual place.
        List<String> local = new ArrayList<>();
        all.get("local").forEach(l -> local.add(l.get("name").asString()));
        assertThat(local).contains("Test Here Org", "Test There Org", "Test Plain Group");

        // Another county's listing drops out; the national line stays.
        assertThat(highlightNames(search("category=" + GROUPS + "&county=Testcounty")))
                .containsExactly("Test Phone Line", "Test Here Org");
        // How: by phone only.
        assertThat(highlightNames(search("category=" + GROUPS + "&format=PHONE"))).containsExactly("Test Phone Line");
        // Page 2, no category, or another category: none.
        assertThat(highlightNames(search("category=" + GROUPS + "&offset=10"))).isEmpty();
        assertThat(highlightNames(search("q=Here"))).isEmpty();
        assertThat(highlightNames(search("category=" + CONSULT))).isEmpty();

        // A stale listing is left out until it is re-verified.
        jdbc.sql("update resource set status = 'STALE' where id = :id").param("id", there.id()).update();
        assertThat(highlightNames(search("category=" + GROUPS))).containsExactly("Test Phone Line", "Test Here Org");
        mvc.perform(get("/api/admin/highlights/" + GROUPS).with(api.admin()))
                .andExpect(jsonPath("$.highlights[0].status").value("STALE"))
                .andExpect(jsonPath("$.highlights[0].shown").value(false));
        // A stale one already highlighted doesn't block reordering the others; it stays, hidden from families.
        set(GROUPS, List.of(choice(here, "Reason here"), choice(line, "Reason line"), choice(there, "Reason there")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.highlights[2].name").value("Test There Org"));
    }

    @Test
    void aDementiaTypeFilterKeepsGeneralHighlightsAndDropsOtherTypes() throws Exception {
        ResourceView general = org("Test General Org", GROUPS, null);
        ResourceView ftd = add(ResourceType.ORGANIZATION, "Test FTD Org", GROUPS, List.of(DementiaType.FTD),
                List.of(Format.IN_PERSON), market, null);
        set(GROUPS, List.of(choice(ftd, "For FTD"), choice(general, "For all"))).andExpect(status().isOk());

        assertThat(highlightNames(search("category=" + GROUPS + "&dementiaType=LEWY_BODY")))
                .containsExactly("Test General Org");
        assertThat(highlightNames(search("category=" + GROUPS + "&dementiaType=FTD")))
                .containsExactly("Test FTD Org", "Test General Org");
    }

    @Test
    void aTopicOfTwoCategoriesShowsThreeAtMostAndEachListingOnce() throws Exception {
        ResourceView both = directory.createLive(Directory.HAND_SOURCE, UUID.randomUUID().toString(),
                new ResourceInput(ResourceType.ORGANIZATION, "Test Both Org", null, List.of(GROUPS, CONSULT),
                        List.of(DementiaType.ALL), List.of(Format.PHONE), null, null, null, null, null, null, null,
                        "555-0142", null, null, null, null, Ownership.NONPROFIT, null), null);
        ResourceView g1 = org("Test G1", GROUPS, null);
        ResourceView g2 = org("Test G2", GROUPS, null);
        ResourceView c1 = org("Test C1", CONSULT, null);
        ResourceView c2 = org("Test C2", CONSULT, null);
        set(GROUPS, List.of(choice(both, "Both"), choice(g1, "G1"), choice(g2, "G2"))).andExpect(status().isOk());
        set(CONSULT, List.of(choice(c1, "C1"), choice(both, "Both again"), choice(c2, "C2"))).andExpect(status().isOk());

        // care_consultation sorts before support_group in the category list (V3).
        List<String> names = highlightNames(search("category=" + GROUPS + "&category=" + CONSULT));
        assertThat(names).hasSize(Highlights.MAX).doesNotHaveDuplicates();
    }
}
