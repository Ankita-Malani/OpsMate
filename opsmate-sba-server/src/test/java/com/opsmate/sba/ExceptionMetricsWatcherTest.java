package com.opsmate.sba;

import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ExceptionMetricsWatcherTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void readsTheCountMeasurementOfTheActuatorMetric() throws Exception {
        var body = mapper.readTree("""
                {"name":"logback.events","measurements":[{"statistic":"COUNT","value":42.0}]}
                """);

        assertThat(ExceptionMetricsWatcher.extractCount(body)).isEqualTo(42.0);
    }

    @Test
    void ignoresOtherStatistics() throws Exception {
        var body = mapper.readTree("""
                {"measurements":[{"statistic":"VALUE","value":9.0},{"statistic":"count","value":3.0}]}
                """);

        assertThat(ExceptionMetricsWatcher.extractCount(body)).isEqualTo(3.0);
    }

    @Test
    void missingMeasurementsMeanZero() throws Exception {
        assertThat(ExceptionMetricsWatcher.extractCount(mapper.readTree("{}"))).isZero();
    }
}
