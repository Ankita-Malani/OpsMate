package com.opsmate.common;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import static org.assertj.core.api.Assertions.assertThat;

class TenantAccessTest {

    private static UsernamePasswordAuthenticationToken basic(String name, String... authorities) {
        return new UsernamePasswordAuthenticationToken(name, "n/a", AuthorityUtils.createAuthorityList(authorities));
    }

    @Test
    void adminRoleMakesAPlatformAdminWithoutTenant() {
        Actor actor = TenantAccess.actorOf(basic("root", "ROLE_ADMIN"));

        assertThat(actor.platformAdmin()).isTrue();
        assertThat(actor.tenantId()).isNull();
        assertThat(actor.canAccess("any-tenant")).isTrue();
    }

    @Test
    void tenantAuthorityBindsTheActorToItsTenant() {
        Actor actor = TenantAccess.actorOf(basic("acme-admin", "ROLE_TENANT_ADMIN", "TENANT_acme"));

        assertThat(actor.platformAdmin()).isFalse();
        assertThat(actor.tenantId()).isEqualTo("acme");
        assertThat(actor.canAccess("acme")).isTrue();
        assertThat(actor.canAccess("globex")).isFalse();
    }

    @Test
    void roleTenantAdminIsNotMistakenForATenantAuthority() {
        assertThat(TenantAccess.actorOf(basic("x", "ROLE_TENANT_ADMIN")).tenantId()).isNull();
    }

    @Test
    void jwtClaimsProvideTenantAndDisplayName() {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "none")
                .subject("subject-id").claim("tenant_id", "acme").claim("preferred_username", "alice").build();

        Actor actor = TenantAccess.actorOf(new JwtAuthenticationToken(jwt, AuthorityUtils.createAuthorityList("ROLE_VIEWER")));

        assertThat(actor).isEqualTo(new Actor("alice", false, "acme"));
    }

    @Test
    void jwtWithoutPreferredUsernameFallsBackToTheSubject() {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject("subject-id").build();

        Actor actor = TenantAccess.actorOf(new JwtAuthenticationToken(jwt, AuthorityUtils.NO_AUTHORITIES));

        assertThat(actor.name()).isEqualTo("subject-id");
        assertThat(actor.tenantId()).isNull();
    }
}
