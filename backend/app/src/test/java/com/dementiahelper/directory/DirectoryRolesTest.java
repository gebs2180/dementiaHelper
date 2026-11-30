package com.dementiahelper.directory;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dementiahelper.TestApi;
import com.dementiahelper.TestListings;
import com.dementiahelper.TestcontainersConfiguration;
import com.dementiahelper.identity.RoleClaimConverter;
import com.dementiahelper.identity.SecurityProperties;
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
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.json.JsonMapper;

/** Who can reach what: families (no token), signed-in users without a role, reviewers, and admins with and without MFA. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class DirectoryRolesTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SecurityProperties security;

    @Autowired
    private JsonMapper json;

    @Autowired
    private Directory directory;

    private TestApi api;
    private ResourceView listing;

    @BeforeEach
    void setUp() {
        api = new TestApi(mvc, security);
        listing = directory.createLive(Directory.HAND_SOURCE, UUID.randomUUID().toString(),
                TestListings.helpline("Test Helpline " + UUID.randomUUID()), null);
    }

    /** An ADMIN token from a login without MFA: the role converter grants nothing for ADMIN. */
    private JwtRequestPostProcessor adminWithoutMfa() {
        return jwt().jwt(b -> b.subject("auth0|admin-no-mfa").claim(security.rolesClaim(), List.of("ADMIN"))
                        .claim("amr", List.of("pwd")))
                .authorities(new RoleClaimConverter(security)::convert);
    }

    private JwtRequestPostProcessor noRole() {
        return api.user("auth0|someone", List.of());
    }

    private JwtRequestPostProcessor reviewer() {
        return api.user("auth0|reviewer-roles", List.of("REVIEWER"));
    }

    private MockHttpServletRequestBuilder createListing() {
        return post("/api/admin/resources").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(TestListings.helpline("Test Helpline " + UUID.randomUUID())));
    }

    @Test
    void publicSearchAndListingsNeedNoToken() throws Exception {
        mvc.perform(get("/api/public/categories")).andExpect(status().isOk()).andExpect(jsonPath("$[0].code").value("helpline"));
        mvc.perform(get("/api/public/resources")).andExpect(status().isOk());
        mvc.perform(get("/api/public/resources/" + listing.id())).andExpect(status().isOk());
    }

    @Test
    void theReviewQueueIsForReviewersAndAdmins() throws Exception {
        for (String url : List.of("/api/review/resources", "/api/review/proposals", "/api/review/reports")) {
            mvc.perform(get(url)).andExpect(status().isUnauthorized());
            mvc.perform(get(url).with(noRole())).andExpect(status().isForbidden());
            mvc.perform(get(url).with(adminWithoutMfa())).andExpect(status().isForbidden());
            mvc.perform(get(url).with(reviewer())).andExpect(status().isOk());
            mvc.perform(get(url).with(api.admin())).andExpect(status().isOk());
        }
        mvc.perform(post("/api/review/resources/" + listing.id() + "/verify")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/review/resources/" + listing.id() + "/verify").with(noRole())).andExpect(status().isForbidden());
    }

    @Test
    void adminEntryNeedsAdminWithMfa() throws Exception {
        mvc.perform(createListing()).andExpect(status().isUnauthorized());
        mvc.perform(createListing().with(noRole())).andExpect(status().isForbidden());
        mvc.perform(createListing().with(reviewer())).andExpect(status().isForbidden());
        mvc.perform(createListing().with(adminWithoutMfa())).andExpect(status().isForbidden());
        mvc.perform(createListing().with(api.admin()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("LIVE"))
                .andExpect(jsonPath("$.source").value("hand"))
                .andExpect(jsonPath("$.lastVerifiedBy").exists());

        String retire = json.writeValueAsString(Map.of("version", listing.version()));
        mvc.perform(post("/api/admin/resources/" + listing.id() + "/retire").with(reviewer())
                .contentType(MediaType.APPLICATION_JSON).content(retire)).andExpect(status().isForbidden());
        mvc.perform(get("/api/public/resources/" + listing.id())).andExpect(status().isOk());
    }

    @Test
    void anAdminEditNeedsTheCurrentVersion() throws Exception {
        String stale = json.writeValueAsString(Map.of("version", listing.version() + 1, "verified", false,
                "resource", TestListings.with(listing.resource(), "Edited")));
        mvc.perform(put("/api/admin/resources/" + listing.id()).with(api.admin())
                        .contentType(MediaType.APPLICATION_JSON).content(stale))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));

        String current = json.writeValueAsString(Map.of("version", listing.version(), "verified", false,
                "resource", TestListings.with(listing.resource(), "Edited")));
        mvc.perform(put("/api/admin/resources/" + listing.id()).with(api.admin())
                        .contentType(MediaType.APPLICATION_JSON).content(current))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(listing.version() + 1))
                .andExpect(jsonPath("$.resource.summary").value("Edited"));

        String retire = json.writeValueAsString(Map.of("version", listing.version() + 1));
        mvc.perform(post("/api/admin/resources/" + listing.id() + "/retire").with(api.admin())
                .contentType(MediaType.APPLICATION_JSON).content(retire)).andExpect(status().isOk());
        mvc.perform(get("/api/public/resources/" + listing.id())).andExpect(status().isNotFound());
    }
}
