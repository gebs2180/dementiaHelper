package com.dementiahelper.identity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Reads roles from the access token's roles claim. ADMIN is granted only for an MFA login (see
 * {@link SecurityProperties#mfa}) unless that check is turned off; an admin who logged in without MFA gets
 * nothing from ADMIN. REVIEWER needs no MFA. Unknown role names are ignored.
 */
public class RoleClaimConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    private final SecurityProperties properties;

    public RoleClaimConverter(SecurityProperties properties) {
        this.properties = properties;
    }

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        List<String> claimed = jwt.hasClaim(properties.rolesClaim())
                ? jwt.getClaimAsStringList(properties.rolesClaim())
                : null;
        if (claimed == null) {
            return List.of();
        }
        List<Role> roles = claimed.stream().map(Role::parse).flatMap(Optional::stream).distinct().toList();
        List<GrantedAuthority> granted = new ArrayList<>();
        if (roles.contains(Role.ADMIN) && (properties.mfa(jwt) || !properties.requireAdminMfa())) {
            granted.add(new SimpleGrantedAuthority(Role.ADMIN.authority()));
        }
        if (roles.contains(Role.REVIEWER)) {
            granted.add(new SimpleGrantedAuthority(Role.REVIEWER.authority()));
        }
        return List.copyOf(granted);
    }
}
