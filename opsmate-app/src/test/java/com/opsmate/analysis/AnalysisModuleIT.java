package com.opsmate.analysis;

import com.opsmate.anomalydetection.MajorAnomalyDetected;
import com.opsmate.common.ErrorSample;
import com.opsmate.common.ErrorStats;
import com.opsmate.knowledge.KnowledgeService;
import com.opsmate.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.ApplicationModuleTest.BootstrapMode;
import org.springframework.modulith.test.Scenario;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static com.opsmate.support.TestData.uniqueApp;
import static com.opsmate.support.TestData.uniqueTenant;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Investigation flow with the LLM and the knowledge base replaced by mocks. */
@ApplicationModuleTest(mode = BootstrapMode.STANDALONE, extraIncludes = "common")
class AnalysisModuleIT extends PostgresIntegrationTest {

    @Autowired
    private InvestigationQuery investigations;
    @MockitoBean
    private InsightGenerator generator;
    @MockitoBean
    private KnowledgeService knowledge;

    private static MajorAnomalyDetected anomaly(String tenant, String app, String sampleMessage) {
        var stats = new ErrorStats("SBA", 12, List.of(new ErrorSample("SBA", Instant.now(), sampleMessage)));
        return new MajorAnomalyDetected(UUID.randomUUID().toString(), UUID.randomUUID(), tenant, app, 12, 10, List.of(stats));
    }

    private void generatorAnswers(String proposedAction) {
        when(generator.modelName()).thenReturn("test-model");
        when(generator.generate(anyString())).thenReturn(new InvestigationResult(
                "Connection pool exhausted", "HIGH", List.of("Restart", "Raise pool size"), List.of("Hikari metrics"),
                proposedAction));
    }

    @Test
    void majorAnomalyBecomesAStoredInvestigationAndACompletedEvent(Scenario scenario) {
        String tenant = uniqueTenant();
        String app = uniqueApp("analysis");
        generatorAnswers(" restart_app ");

        scenario.publish(anomaly(tenant, app, "ERROR timeout token=s3cr3t"))
                .andWaitForEventOfType(InvestigationCompleted.class)
                .matching(e -> e.appName().equals(app))
                .toArriveAndVerify(done -> {
                    assertThat(done.tenantId()).isEqualTo(tenant);
                    assertThat(done.result().proposedAction()).isEqualTo("RESTART_APP");
                    assertThat(done.result().rootCause()).isEqualTo("Connection pool exhausted");
                });

        assertThat(investigations.recent(app, 10)).singleElement().satisfies(v -> {
            assertThat(v.confidence()).isEqualTo("HIGH");
            assertThat(v.recommendedActions()).containsExactly("Restart", "Raise pool size");
            assertThat(v.model()).isEqualTo("test-model");
            assertThat(v.evidence()).doesNotContain("s3cr3t");
        });
    }

    @Test
    void promptSentToTheModelIsRedacted(Scenario scenario) {
        String app = uniqueApp("prompt");
        generatorAnswers("NONE");

        scenario.publish(anomaly(uniqueTenant(), app, "ERROR login failed password=hunter2 user jane@example.com"))
                .andWaitForEventOfType(InvestigationCompleted.class)
                .matching(e -> e.appName().equals(app))
                .toArrive();

        var prompt = ArgumentCaptor.forClass(String.class);
        verify(generator).generate(prompt.capture());
        assertThat(prompt.getValue()).contains(app).doesNotContain("hunter2").doesNotContain("jane@example.com");
    }

    @Test
    void missingProposedActionMeansNone(Scenario scenario) {
        String app = uniqueApp("none");
        generatorAnswers(null);

        scenario.publish(anomaly(uniqueTenant(), app, "ERROR x"))
                .andWaitForEventOfType(InvestigationCompleted.class)
                .matching(e -> e.appName().equals(app))
                .toArriveAndVerify(done -> assertThat(done.result().proposedAction()).isEqualTo("NONE"));
    }

    @Test
    void completedInvestigationFeedsTheKnowledgeBase(Scenario scenario) {
        String tenant = uniqueTenant();
        String app = uniqueApp("loop");
        generatorAnswers("NONE");
        when(knowledge.search(eq(tenant), eq(app), anyString(), anyInt())).thenReturn(List.of("older incident"));

        scenario.publish(anomaly(tenant, app, "ERROR y"))
                .andWaitForEventOfType(InvestigationCompleted.class)
                .matching(e -> e.appName().equals(app))
                .toArrive();

        verify(knowledge).ingest(eq(tenant), eq(app), eq("incident"), anyString(), any());
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(generator).generate(prompt.capture());
        assertThat(prompt.getValue()).contains("older incident");
    }

    @Test
    void recentCanBeFilteredByApp(Scenario scenario) {
        String app = uniqueApp("filter");
        generatorAnswers("NONE");

        scenario.publish(anomaly(uniqueTenant(), app, "ERROR z"))
                .andWaitForStateChange(() -> investigations.recent(app, 10), list -> !list.isEmpty())
                .andVerify(list -> assertThat(list).extracting(InvestigationResponse::appName).containsOnly(app));

        assertThat(investigations.recent(uniqueApp("nobody"), 10)).isEmpty();
    }
}
