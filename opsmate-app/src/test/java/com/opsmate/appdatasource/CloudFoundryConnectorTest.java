package com.opsmate.appdatasource;

import com.opsmate.common.ErrorStats;
import com.opsmate.tenantregistry.AppRegistration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class CloudFoundryConnectorTest {

    private MockRestServiceServer server;
    private CloudFoundryConnector connector;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();
        connector = new CloudFoundryConnector("https://api.cf.example.com", "https://log-cache.cf.example.com", "tkn", builder);
    }

    private static String line(String text, long nanos) {
        String payload = Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
        return "{\"timestamp\":%d,\"log\":{\"payload\":\"%s\"}}".formatted(nanos, payload);
    }

    private static AppRegistration app(String guid) {
        var app = new AppRegistration();
        app.setAppName("payments-service");
        app.setCfAppGuid(guid);
        return app;
    }

    @Test
    void countsOnlyErrorLinesFromTheLogCacheOfTheRegisteredGuid() {
        String body = "{\"envelopes\":{\"batch\":[%s,%s,%s]}}".formatted(
                line("INFO all good", 1_000_000_000L),
                line("ERROR db unreachable", 2_000_000_000L),
                line("java.lang.IllegalStateException: boom", 3_000_000_000L));
        server.expect(requestTo(startsWith("https://log-cache.cf.example.com/api/v1/read/guid-1")))
                .andExpect(header("Authorization", "Bearer tkn"))
                .andExpect(queryParam("envelope_types", "LOG"))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        ErrorStats stats = connector.fetch(app("guid-1"), Duration.ofMinutes(15));

        assertThat(connector.name()).isEqualTo("CLOUDFOUNDRY");
        assertThat(stats.errorCount()).isEqualTo(2);
        assertThat(stats.samples()).extracting("message").containsExactly("ERROR db unreachable",
                "java.lang.IllegalStateException: boom");
        server.verify();
    }

    @Test
    void guidIsLookedUpByNameWhenTheRegistrationHasNone() {
        server.expect(requestTo("https://api.cf.example.com/v3/apps?names=payments-service"))
                .andRespond(withSuccess("{\"resources\":[{\"guid\":\"found-guid\"}]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(startsWith("https://log-cache.cf.example.com/api/v1/read/found-guid")))
                .andRespond(withSuccess("{\"envelopes\":{\"batch\":[]}}", MediaType.APPLICATION_JSON));

        assertThat(connector.fetch(app(null), Duration.ofMinutes(15)).errorCount()).isZero();
        server.verify();
    }

    @Test
    void unknownAppYieldsAnEmptyResult() {
        server.expect(requestTo("https://api.cf.example.com/v3/apps?names=payments-service"))
                .andRespond(withSuccess("{\"resources\":[]}", MediaType.APPLICATION_JSON));

        assertThat(connector.fetch(app(null), Duration.ofMinutes(15))).isEqualTo(ErrorStats.empty("CLOUDFOUNDRY"));
        server.verify();
    }
}
