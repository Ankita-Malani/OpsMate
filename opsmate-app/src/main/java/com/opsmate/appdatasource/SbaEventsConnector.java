package com.opsmate.appdatasource;

import com.opsmate.common.ErrorSample;
import com.opsmate.common.ErrorStats;
import com.opsmate.eventingest.RawEventQuery;
import com.opsmate.tenantregistry.AppRegistration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * SBA as a source: the SBA server's exception watcher already measured error growth and shipped it in the
 * failure events (errorDelta), so the count for a window is simply the sum of what was reported in that window.
 * Stateless and multi-instance safe (replaces the earlier in-memory baseline connector).
 */
@Component
@RequiredArgsConstructor
class SbaEventsConnector implements LogSourceConnector {

    private final RawEventQuery events;

    @Override
    public String name() {
        return "SBA";
    }

    @Override
    public ErrorStats fetch(AppRegistration app, Duration window) {
        Instant since = Instant.now().minus(window);
        long count = events.errorDeltaSince(app.getAppName(), since);
        List<ErrorSample> samples = events.recentSamples(app.getAppName(), since, 10).stream()
                .map(s -> new ErrorSample(name(), s.time(), s.message()))
                .toList();
        return new ErrorStats(name(), count, samples);
    }
}
