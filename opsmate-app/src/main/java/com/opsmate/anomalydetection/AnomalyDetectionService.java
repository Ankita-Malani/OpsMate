package com.opsmate.anomalydetection;

import tools.jackson.databind.ObjectMapper;
import com.opsmate.appdatasource.ConnectorRegistry;
import com.opsmate.common.ErrorStats;
import com.opsmate.eventingest.FailureReceived;
import com.opsmate.tenantregistry.RegistrationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Cheap gate in front of the LLM: count errors across the app's configured sources, store the evaluation
 * (major or not) and raise MajorAnomalyDetected only when the configured threshold is exceeded.
 *
 * Failure kinds:
 *  - function failure  (status EXCEPTIONS): only the error counts matter.
 *  - env / deployment failure (status DOWN/OFFLINE/OUT_OF_SERVICE): the app may log few errors while it is dead,
 *    so a health failure adds a configurable weight (opsmate.anomaly.down-weight) to the total.
 */
@Slf4j
@Service
@RequiredArgsConstructor
class AnomalyDetectionService {

    private final RegistrationService registrations;
    private final ConnectorRegistry connectors;
    private final AnomalyEventRepository repository;
    private final ApplicationEventPublisher events;
    private final ObjectMapper mapper;
    @Value("${opsmate.anomaly.down-weight:5}")
    private final long downWeight;

    @ApplicationModuleListener
    void evaluateFailure(FailureReceived event) {
        var maybeApp = registrations.findActive(event.appName());
        if (maybeApp.isEmpty()) {
            log.info("Ignoring failure of unregistered app '{}'", event.appName());
            return;
        }
        var app = maybeApp.get();

        Instant cooldownStart = Instant.now().minus(Duration.ofMinutes(app.getCooldownMinutes()));
        if (repository.existsByAppNameAndMajorTrueAndCreatedAtAfter(app.getAppName(), cooldownStart)) {
            log.info("{} is in cooldown, skipping", app.getAppName());
            return;
        }

        List<ErrorStats> stats = new ArrayList<>(connectors.statsFor(app, Duration.ofMinutes(app.getWindowMinutes())));
        if (event.healthFailure()) {
            stats.add(new ErrorStats("HEALTH:" + event.status(), downWeight, List.of()));
        }
        long total = stats.stream().mapToLong(ErrorStats::errorCount).sum();
        boolean major = total > app.getErrorThreshold();

        var record = AnomalyEvent.builder()
                .eventId(event.eventId())
                .tenantId(app.getTenantId())
                .appName(app.getAppName())
                .errorCount(total)
                .threshold(app.getErrorThreshold())
                .major(major)
                .stats(toJson(stats))
                .build();
        repository.save(record);

        if (major) {
            log.warn("MAJOR anomaly for {} ({}): {} errors > threshold {}",
                    app.getAppName(), event.status(), total, app.getErrorThreshold());
            events.publishEvent(new MajorAnomalyDetected(event.eventId(), record.getId(), app.getTenantId(),
                    app.getAppName(), total, app.getErrorThreshold(), stats));
        } else {
            log.info("{} ({}): {} errors <= threshold {} - not major, recorded only",
                    app.getAppName(), event.status(), total, app.getErrorThreshold());
        }
    }

    private String toJson(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception e) {
            log.warn("Could not serialize stats: {}", e.toString());
            return "[]";
        }
    }
}
