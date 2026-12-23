package com.opsmate.appdatasource;

import com.opsmate.common.ErrorSample;
import com.opsmate.common.ErrorStats;
import com.opsmate.tenantregistry.AppRegistration;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Local demo source: always reports threshold + 5 errors with a few sample lines, so a registration with
 * sources "DEMO" produces a major anomaly without any real log platform. Active only in the "local" profile.
 */
@Component
@Profile("local")
class DemoConnector implements LogSourceConnector {

    @Override
    public String name() {
        return "DEMO";
    }

    @Override
    public ErrorStats fetch(AppRegistration app, Duration window) {
        Instant now = Instant.now();
        return new ErrorStats(name(), app.getErrorThreshold() + 5L, List.of(
                new ErrorSample(name(), now.minusSeconds(30),
                        "ERROR PaymentGateway timeout after 30000ms calling https://pay.example.com/charge"),
                new ErrorSample(name(), now.minusSeconds(20),
                        "ERROR HikariPool-1 - Connection is not available, request timed out after 30000ms"),
                new ErrorSample(name(), now.minusSeconds(10),
                        "ERROR java.net.SocketTimeoutException: Read timed out user=jane.doe@example.com")));
    }
}
