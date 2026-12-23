package com.opsmate.appdatasource;

import com.opsmate.common.ErrorStats;
import com.opsmate.tenantregistry.AppRegistration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Fans out to the connectors an app is configured for. One failing source never blocks the others. */
@Slf4j
@Service
public class ConnectorRegistry {

    private final Map<String, LogSourceConnector> connectors;

    ConnectorRegistry(List<LogSourceConnector> connectors) {
        this.connectors = connectors.stream().collect(Collectors.toMap(LogSourceConnector::name, Function.identity()));
    }

    public List<ErrorStats> statsFor(AppRegistration app, Duration window) {
        return app.sourceSet().stream().map(source -> {
            var connector = connectors.get(source);
            if (connector == null) {
                log.warn("No connector '{}' available (app {})", source, app.getAppName());
                return ErrorStats.empty(source);
            }
            try {
                return connector.fetch(app, window);
            } catch (Exception e) {
                log.error("Connector {} failed for {}: {}", source, app.getAppName(), e.toString());
                return ErrorStats.empty(source);
            }
        }).toList();
    }
}
