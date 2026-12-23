package com.opsmate.common;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Builds the {@link Actor} from the security context.
 *  - jwt mode:   tenant = claim "tenant_id", name = "preferred_username" or the subject.
 *  - basic mode: tenant = an authority named TENANT_<id> (see SecurityConfig).
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TenantAccess {

    public static Actor actorOf(Authentication auth) {
        boolean admin = auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        String name = auth.getName();
        String tenant = null;
        if (auth.getPrincipal() instanceof Jwt jwt) {
            tenant = jwt.getClaimAsString("tenant_id");
            String preferred = jwt.getClaimAsString("preferred_username");
            if (preferred != null && !preferred.isBlank()) {
                name = preferred;
            }
        }
        if (tenant == null) {
            for (GrantedAuthority a : auth.getAuthorities()) {
                if (a.getAuthority().startsWith("TENANT_")) {
                    tenant = a.getAuthority().substring("TENANT_".length());
                    break;
                }
            }
        }
        return new Actor(name, admin, tenant == null || tenant.isBlank() ? null : tenant);
    }
}
