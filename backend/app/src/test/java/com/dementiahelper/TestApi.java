package com.dementiahelper;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import com.dementiahelper.identity.RoleClaimConverter;
import com.dementiahelper.identity.SecurityProperties;
import java.util.List;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Calls the API as a given user in integration tests. */
public class TestApi {

    private final MockMvc mvc;
    private final SecurityProperties security;

    public TestApi(MockMvc mvc, SecurityProperties security) {
        this.mvc = mvc;
        this.security = security;
    }

    /** A token with these roles and MFA done, run through the real role converter. */
    public JwtRequestPostProcessor user(String subject, List<String> roles) {
        return jwt()
                .jwt(b -> b.subject(subject).claim(security.rolesClaim(), roles).claim(security.mfaClaim(), true))
                .authorities(new RoleClaimConverter(security)::convert);
    }

    public JwtRequestPostProcessor admin() {
        return user("auth0|admin", List.of("ADMIN"));
    }

    public ResultActions get(String url, JwtRequestPostProcessor who) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url).with(who));
    }
}
