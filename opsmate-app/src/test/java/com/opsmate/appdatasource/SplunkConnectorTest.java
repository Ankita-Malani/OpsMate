package com.opsmate.appdatasource;

import tools.jackson.databind.ObjectMapper;
import com.opsmate.common.ErrorStats;
import com.opsmate.tenantregistry.AppRegistration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class SplunkConnectorTest {

    private MockRestServiceServer server;
    private SplunkConnector connector;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        connector = new SplunkConnector("https://splunk.example.com:8089", "tkn", builder, new ObjectMapper());
    }

    private static AppRegistration app(String index) {
        var app = new AppRegistration();
        app.setAppName("payments-service");
        app.setSplunkIndex(index);
        return app;
    }

    @Test
    void countsResultLinesAndKeepsSamples() {
        String ndjson = """
                {"preview":true}
                {"result":{"_time":"2026-01-01T10:00:00Z","_raw":"ERROR one"}}
                {"result":{"_time":"2026-01-01T10:00:05Z","_raw":"ERROR two"}}

                not json at all
                """;
        server.expect(requestTo("https://splunk.example.com:8089/services/search/jobs/export"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer tkn"))
                .andExpect(content().string(containsString("index%3Dpayments")))
                .andRespond(withSuccess(ndjson, MediaType.TEXT_PLAIN));

        ErrorStats stats = connector.fetch(app("payments"), Duration.ofMinutes(15));

        assertThat(connector.name()).isEqualTo("SPLUNK");
        assertThat(stats.errorCount()).isEqualTo(2);
        assertThat(stats.samples()).extracting("message").containsExactly("ERROR one", "ERROR two");
        server.verify();
    }

    @Test
    void appWithoutIndexIsNotQueried() {
        assertThat(connector.fetch(app(" "), Duration.ofMinutes(15))).isEqualTo(ErrorStats.empty("SPLUNK"));
        server.verify(); // no request was expected
    }

    @Test
    void indexIsSanitisedBeforeItReachesTheQuery() {
        server.expect(requestTo("https://splunk.example.com:8089/services/search/jobs/export"))
                .andExpect(content().string(containsString("index%3Dmaindelete+%28")))
                .andRespond(withSuccess("", MediaType.TEXT_PLAIN));

        assertThat(connector.fetch(app("main | delete"), Duration.ofMinutes(5)).errorCount()).isZero();
        server.verify();
    }
}
