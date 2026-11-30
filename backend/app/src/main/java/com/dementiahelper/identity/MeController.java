package com.dementiahelper.identity;

import java.util.ArrayList;
import java.util.List;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Who the caller is, as the API sees them. Lets the SPA (and you) check the auth wiring. */
@RestController
class MeController {

    /**
     * @param roles        the roles the API grants: ADMIN (MFA-gated) and REVIEWER
     * @param claimedRoles roles as they arrived in the token's roles claim (empty if the claim is missing)
     * @param mfa          whether the token shows an MFA login
     */
    record Me(String subject, String issuer, List<String> roles, List<String> claimedRoles, boolean mfa) {
    }

    private final SecurityProperties properties;
    private final CurrentUser currentUser;

    MeController(SecurityProperties properties, CurrentUser currentUser) {
        this.properties = properties;
        this.currentUser = currentUser;
    }

    @GetMapping("/api/me")
    Me me(JwtAuthenticationToken auth) {
        Jwt jwt = auth.getToken();
        // Records the user on first sign-in, so review decisions can name who made them.
        currentUser.get();

        List<String> roles = new ArrayList<>();
        if (currentUser.isAdmin()) {
            roles.add(Role.ADMIN.name());
        }
        if (currentUser.isReviewer()) {
            roles.add(Role.REVIEWER.name());
        }

        List<String> claimed = jwt.hasClaim(properties.rolesClaim()) ? jwt.getClaimAsStringList(properties.rolesClaim()) : null;
        Object issuer = jwt.getClaims().get("iss");
        return new Me(auth.getName(), issuer == null ? null : issuer.toString(), roles,
                claimed == null ? List.of() : claimed, properties.mfa(jwt));
    }
}
