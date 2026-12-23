package com.opsmate.sba;

import de.codecentric.boot.admin.server.config.AdminServerProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/**
 * Basic auth for the SBA UI/API and for client self-registration (clients send the same credentials via
 * spring.boot.admin.client.username/password). Credentials come from env vars - there are no defaults in prod.
 */
@Configuration
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    UserDetailsService users(PasswordEncoder encoder,
                             @Value("${opsmate.sba.user}") String user,
                             @Value("${opsmate.sba.password}") String password) {
        return new InMemoryUserDetailsManager(User.withUsername(user).password(encoder.encode(password)).roles("ADMIN").build());
    }

    @Bean
    SecurityFilterChain chain(HttpSecurity http, AdminServerProperties admin) throws Exception {
        String ctx = admin.getContextPath();
        PathPatternRequestMatcher.Builder matcher = PathPatternRequestMatcher.withDefaults();
        http.authorizeHttpRequests(a -> a
                        .requestMatchers(ctx + "/assets/**", ctx + "/login", "/actuator/health/**").permitAll()
                        .anyRequest().authenticated())
                .formLogin(f -> f.loginPage(ctx + "/login").defaultSuccessUrl(ctx + "/", true))
                .logout(l -> l.logoutUrl(ctx + "/logout"))
                .httpBasic(Customizer.withDefaults())
                .csrf(c -> c
                        .ignoringRequestMatchers(
                                matcher.matcher(HttpMethod.POST, ctx + "/instances"),
                                matcher.matcher(HttpMethod.DELETE, ctx + "/instances/*"),
                                matcher.matcher("/actuator/**")));
        return http.build();
    }
}
