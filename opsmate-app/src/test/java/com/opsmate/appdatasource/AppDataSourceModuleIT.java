package com.opsmate.appdatasource;

import com.opsmate.common.ErrorStats;
import com.opsmate.eventingest.RawEventQuery;
import com.opsmate.support.PostgresIntegrationTest;
import com.opsmate.tenantregistry.AppRegistration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.ApplicationModuleTest.BootstrapMode;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/** Connector fan-out with the SBA event store mocked (this module only depends on its public query API). */
@ApplicationModuleTest(mode = BootstrapMode.STANDALONE, extraIncludes = "common")
class AppDataSourceModuleIT extends PostgresIntegrationTest {

    private static final Duration WINDOW = Duration.ofMinutes(15);

    @Autowired
    private ConnectorRegistry registry;
    @MockitoBean
    private RawEventQuery rawEvents;

    private static AppRegistration app(String sources, int threshold) {
        var app = new AppRegistration();
        app.setAppName("payments-service");
        app.setSources(sources);
        app.setErrorThreshold(threshold);
        return app;
    }

    private static long total(List<ErrorStats> stats) {
        return stats.stream().mapToLong(ErrorStats::errorCount).sum();
    }

    @Test
    void sumsEverySourceTheAppIsConfiguredFor() {
        when(rawEvents.errorDeltaSince(eq("payments-service"), any(Instant.class))).thenReturn(3L);
        when(rawEvents.recentSamples(anyString(), any(Instant.class), anyInt()))
                .thenReturn(List.of(new RawEventQuery.Sample(Instant.now(), "ERROR boom")));

        List<ErrorStats> stats = registry.statsFor(app("SBA,DEMO", 10), WINDOW);

        assertThat(stats).extracting(ErrorStats::source).containsExactlyInAnyOrder("SBA", "DEMO");
        assertThat(total(stats)).isEqualTo(3 + 15); // SBA reported 3, the DEMO connector reports threshold + 5
        assertThat(stats.stream().filter(s -> s.source().equals("SBA")).findFirst().orElseThrow().samples())
                .extracting("message").containsExactly("ERROR boom");
    }

    @Test
    void sourceWithoutConnectorYieldsAnEmptyResult() {
        List<ErrorStats> stats = registry.statsFor(app("CLOUDFOUNDRY", 10), WINDOW);

        assertThat(stats).containsExactly(ErrorStats.empty("CLOUDFOUNDRY"));
    }

    @Test
    void failingConnectorDoesNotBlockTheOthers() {
        when(rawEvents.errorDeltaSince(anyString(), any(Instant.class)))
                .thenThrow(new IllegalStateException("db down"));

        List<ErrorStats> stats = registry.statsFor(app("SBA,DEMO", 10), WINDOW);

        assertThat(stats).hasSize(2);
        assertThat(stats.stream().filter(s -> s.source().equals("SBA")).findFirst().orElseThrow().errorCount()).isZero();
        assertThat(stats.stream().filter(s -> s.source().equals("DEMO")).findFirst().orElseThrow().errorCount()).isEqualTo(15);
    }
}
