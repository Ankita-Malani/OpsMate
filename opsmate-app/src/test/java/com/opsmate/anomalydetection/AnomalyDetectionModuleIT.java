package com.opsmate.anomalydetection;

import com.opsmate.eventingest.FailureReceived;
import com.opsmate.support.PostgresIntegrationTest;
import com.opsmate.tenantregistry.RegistrationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.ApplicationModuleTest.BootstrapMode;
import org.springframework.modulith.test.Scenario;

import java.util.List;
import java.util.UUID;

import static com.opsmate.support.TestData.ADMIN;
import static com.opsmate.support.TestData.registration;
import static com.opsmate.support.TestData.uniqueApp;
import static com.opsmate.support.TestData.uniqueTenant;
import static org.assertj.core.api.Assertions.assertThat;

/** Threshold gate with the real registry, connectors and event store (DEMO source = threshold + 5 errors). */
@ApplicationModuleTest(mode = BootstrapMode.DIRECT_DEPENDENCIES)
class AnomalyDetectionModuleIT extends PostgresIntegrationTest {

    @Autowired
    private RegistrationService registrations;
    @Autowired
    private AnomalyQuery anomalies;

    private String register(int threshold, String source) {
        String app = uniqueApp("anomaly");
        registrations.register(ADMIN, registration(uniqueTenant(), app, threshold, List.of(source)));
        return app;
    }

    private static FailureReceived failure(String app, String status) {
        return new FailureReceived(UUID.randomUUID().toString(), app, status);
    }

    @Test
    void errorsAboveTheThresholdRaiseAMajorAnomaly(Scenario scenario) {
        String app = register(3, "DEMO");

        scenario.publish(failure(app, "EXCEPTIONS"))
                .andWaitForEventOfType(MajorAnomalyDetected.class)
                .matching(e -> e.appName().equals(app))
                .toArriveAndVerify(major -> {
                    assertThat(major.errorCount()).isEqualTo(8); // DEMO reports threshold + 5
                    assertThat(major.threshold()).isEqualTo(3);
                    assertThat(major.stats()).extracting("source").containsExactly("DEMO");
                });

        assertThat(anomalies.recent(app, 10)).singleElement().satisfies(a -> assertThat(a.major()).isTrue());
    }

    @Test
    void errorsBelowTheThresholdAreRecordedButNotMajor(Scenario scenario) {
        String app = register(3, "SBA"); // no raw events stored for this app -> 0 errors

        scenario.publish(failure(app, "EXCEPTIONS"))
                .andWaitForStateChange(() -> anomalies.recent(app, 10), list -> !list.isEmpty())
                .andVerify(list -> assertThat(list).singleElement().satisfies(a -> {
                    assertThat(a.major()).isFalse();
                    assertThat(a.errorCount()).isZero();
                }));
    }

    @Test
    void healthFailureAddsTheDownWeightSoADeadAppWithFewLogsIsStillMajor(Scenario scenario) {
        String app = register(3, "SBA"); // down-weight 5 > threshold 3

        scenario.publish(failure(app, "DOWN"))
                .andWaitForEventOfType(MajorAnomalyDetected.class)
                .matching(e -> e.appName().equals(app))
                .toArriveAndVerify(major -> assertThat(major.stats()).extracting("source").contains("HEALTH:DOWN"));
    }
}
