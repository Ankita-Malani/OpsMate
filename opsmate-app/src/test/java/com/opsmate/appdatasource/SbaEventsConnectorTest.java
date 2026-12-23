package com.opsmate.appdatasource;

import com.opsmate.common.ErrorStats;
import com.opsmate.eventingest.RawEventQuery;
import com.opsmate.tenantregistry.AppRegistration;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SbaEventsConnectorTest {

    private final RawEventQuery events = mock(RawEventQuery.class);
    private final SbaEventsConnector connector = new SbaEventsConnector(events);

    @Test
    void reportsTheSummedDeltaAndSamplesOfTheWindow() {
        var app = new AppRegistration();
        app.setAppName("payments-service");
        when(events.errorDeltaSince(eq("payments-service"), any(Instant.class))).thenReturn(7L);
        when(events.recentSamples(eq("payments-service"), any(Instant.class), eq(10)))
                .thenReturn(List.of(new RawEventQuery.Sample(Instant.parse("2026-01-01T00:00:00Z"), "ERROR boom")));

        ErrorStats stats = connector.fetch(app, Duration.ofMinutes(15));

        assertThat(connector.name()).isEqualTo("SBA");
        assertThat(stats.source()).isEqualTo("SBA");
        assertThat(stats.errorCount()).isEqualTo(7);
        assertThat(stats.samples()).singleElement().satisfies(s -> {
            assertThat(s.source()).isEqualTo("SBA");
            assertThat(s.message()).isEqualTo("ERROR boom");
        });
    }
}
