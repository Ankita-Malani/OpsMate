package com.opsmate.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoders;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * API security. Roles: VIEWER (read), APPROVER (decide on remediations), ADMIN (register apps + everything).
 *
 *  opsmate.security.mode=jwt   (production) Entra ID / any OIDC issuer; roles come from the "roles" claim
 *                               (Entra App Roles: VIEWER, APPROVER, ADMIN). Needs opsmate.security.issuer-uri.
 *  opsmate.security.mode=basic (local / demo) three in-memory users, passwords from properties.
 *
 * The approver recorded on a remediation is the authenticated principal's name, never a client-supplied header.
 */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain apiChain(HttpSecurity http, @Value("${opsmate.security.mode:jwt}") String mode) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable) // stateless: bearer token or basic header, no browser session
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .cors(Customizer.withDefaults())
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers("/actuator/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/remediations/*/decision")
                        .hasAnyRole("APPROVER", "ADMIN")
                        // registry: reads need a tenant-bound or admin account (tenant isolation is in the service);
                        // writes need ADMIN (any tenant) or TENANT_ADMIN (own tenant only)
                        .requestMatchers(HttpMethod.GET, "/registrations/**")
                        .hasAnyRole("VIEWER", "APPROVER", "ADMIN", "TENANT_ADMIN")
                        .requestMatchers("/registrations/**").hasAnyRole("ADMIN", "TENANT_ADMIN")
                        .requestMatchers(HttpMethod.GET, "/remediations/**", "/incidents/**", "/anomalies/**",
                                "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                        .hasAnyRole("VIEWER", "APPROVER", "ADMIN")
                        .anyRequest().denyAll());
        if ("jwt".equals(mode)) {
            http.oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(rolesFromClaim())));
        } else {
            http.httpBasic(Customizer.withDefaults());
        }
        return http.build();
    }

    private JwtAuthenticationConverter rolesFromClaim() {
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            List<String> roles = jwt.getClaimAsStringList("roles");
            Collection<GrantedAuthority> out = new ArrayList<>();
            if (roles != null) {
                roles.forEach(r -> out.add(new SimpleGrantedAuthority("ROLE_" + r)));
            }
            return out;
        });
        return converter;
    }

    @Bean
    @ConditionalOnProperty(name = "opsmate.security.mode", havingValue = "jwt", matchIfMissing = true)
    JwtDecoder jwtDecoder(@Value("${opsmate.security.issuer-uri}") String issuer) {
        return JwtDecoders.fromIssuerLocation(issuer);
    }

    @Bean
    @ConditionalOnProperty(name = "opsmate.security.mode", havingValue = "basic")
    UserDetailsService basicUsers(@Value("${opsmate.security.viewer-password}") String viewer,
                                  @Value("${opsmate.security.approver-password}") String approver,
                                  @Value("${opsmate.security.admin-password}") String admin,
                                  @Value("${opsmate.security.tenant-admin-password}") String tenantAdmin) {
        PasswordEncoder enc = PasswordEncoderFactories.createDelegatingPasswordEncoder();
        return new InMemoryUserDetailsManager(
                User.withUsername("viewer").password(enc.encode(viewer)).roles("VIEWER").build(),
                User.withUsername("approver").password(enc.encode(approver)).roles("APPROVER", "VIEWER").build(),
                User.withUsername("admin").password(enc.encode(admin)).roles("ADMIN").build(),
                // tenant-bound account: TENANT_acme authority is read by TenantAccess
                User.withUsername("acme-admin").password(enc.encode(tenantAdmin))
                        .authorities("ROLE_TENANT_ADMIN", "TENANT_acme").build());
    }
}
