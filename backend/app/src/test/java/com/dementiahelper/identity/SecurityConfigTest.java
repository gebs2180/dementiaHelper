package com.dementiahelper.identity;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.dementiahelper.TestcontainersConfiguration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class SecurityConfigTest {

    private static final String ROLES = "https://dementiahelper.app/roles";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private SecurityProperties properties;

    @Autowired
    private JdbcClient jdbc;

    /** A token run through the real role converter, as a validated provider token would be. */
    private JwtRequestPostProcessor token(String subject, List<String> roles, List<String> amr) {
        return jwt()
                .jwt(builder -> builder.subject(subject).issuer("https://example.test/").claim(ROLES, roles).claim("amr", amr))
                .authorities(new RoleClaimConverter(properties)::convert);
    }

    private JwtRequestPostProcessor token(List<String> roles, List<String> amr) {
        return token("auth0|zach", roles, amr);
    }

    @Test
    void healthIsPublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void publicRoutesNeedNoToken() throws Exception {
        // Families never sign in: the directory lives under /api/public. Nothing is mapped there yet, so an anonymous
        // call reaches the app and gets 404, not 401.
        mvc.perform(get("/api/public/anything")).andExpect(status().isNotFound());
    }

    @Test
    void apiRequiresAToken() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/review/anything")).andExpect(status().isUnauthorized());
    }

    @Test
    void fakeBearerTokensAreRejectedWithoutAnIssuer() throws Exception {
        mvc.perform(get("/api/me").header("Authorization", "Bearer not-a-real-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void meReturnsSubjectAndRolesAndRecordsTheUser() throws Exception {
        mvc.perform(get("/api/me").with(token("auth0|me-test", List.of("ADMIN", "REVIEWER", "family"), List.of("mfa"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value("auth0|me-test"))
                .andExpect(jsonPath("$.issuer").value("https://example.test/"))
                .andExpect(jsonPath("$.roles[0]").value("ADMIN"))
                .andExpect(jsonPath("$.roles[1]").value("REVIEWER"))
                .andExpect(jsonPath("$.roles.length()").value(2))
                .andExpect(jsonPath("$.claimedRoles.length()").value(3))
                .andExpect(jsonPath("$.mfa").value(true));
        org.assertj.core.api.Assertions.assertThat(
                jdbc.sql("select count(*) from app_user where subject = 'auth0|me-test'").query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void reviewerReachesReviewButNotAdmin() throws Exception {
        mvc.perform(get("/api/review/anything").with(token(List.of("REVIEWER"), List.of("pwd"))))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/admin/anything").with(token(List.of("REVIEWER"), List.of("pwd"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void aSignedInUserWithNoRoleReachesNeither() throws Exception {
        mvc.perform(get("/api/review/anything").with(token(List.of(), List.of("pwd")))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/anything").with(token(List.of(), List.of("pwd")))).andExpect(status().isForbidden());
    }

    @Test
    void adminWithoutMfaIsNotAdmin() throws Exception {
        mvc.perform(get("/api/admin/anything").with(token(List.of("ADMIN"), List.of("pwd"))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/review/anything").with(token(List.of("ADMIN"), List.of("pwd"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminWithMfaReachesAdminAndReview() throws Exception {
        mvc.perform(get("/api/admin/anything").with(token(List.of("ADMIN"), List.of("pwd", "mfa"))))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/review/anything").with(token(List.of("ADMIN"), List.of("pwd", "mfa"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void nonApiPathsAreDenied() throws Exception {
        mvc.perform(get("/actuator/env").with(token(List.of("ADMIN"), List.of("mfa"))))
                .andExpect(status().isForbidden());
    }
}
