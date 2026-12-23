package com.opsmate.incidentapi;

import org.junit.jupiter.api.Test;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CorsConfigTest {

    /** CorsRegistry exposes its configurations only to subclasses. */
    private static final class InspectableRegistry extends CorsRegistry {
        Map<String, CorsConfiguration> configurations() {
            return getCorsConfigurations();
        }
    }

    @Test
    void everyResourceAllowsTheConfiguredOriginAndPatch() {
        var registry = new InspectableRegistry();

        new CorsConfig(new String[] {"http://localhost:3000"}).addCorsMappings(registry);

        assertThat(registry.configurations()).containsOnlyKeys(
                "/registrations/**", "/remediations/**", "/incidents/**", "/anomalies/**");
        registry.configurations().values().forEach(c -> {
            assertThat(c.getAllowedOrigins()).containsExactly("http://localhost:3000");
            assertThat(c.getAllowedMethods()).contains("GET", "POST", "PUT", "PATCH", "DELETE");
        });
    }
}
