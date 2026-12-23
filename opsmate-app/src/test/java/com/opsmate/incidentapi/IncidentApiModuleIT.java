package com.opsmate.incidentapi;

import com.opsmate.analysis.InvestigationQuery;
import com.opsmate.analysis.InvestigationResponse;
import com.opsmate.anomalydetection.AnomalyQuery;
import com.opsmate.anomalydetection.AnomalyResponse;
import com.opsmate.remediation.RemediationAction;
import com.opsmate.remediation.RemediationService;
import com.opsmate.remediation.RemediationStatus;
import com.opsmate.remediation.RemediationResponse;
import com.opsmate.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.ApplicationModuleTest.BootstrapMode;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.opsmate.support.TestData.viewer;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Read API with the three modules it aggregates replaced by mocks. */
@ApplicationModuleTest(mode = BootstrapMode.STANDALONE, extraIncludes = "common")
@AutoConfigureMockMvc
class IncidentApiModuleIT extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private InvestigationQuery investigations;
    @MockitoBean
    private AnomalyQuery anomalies;
    @MockitoBean
    private RemediationService remediations;

    private static InvestigationResponse investigation(UUID id, UUID anomalyId) {
        return new InvestigationResponse(id, "acme", "payments-service", 12, "HIGH", "pool exhausted",
                List.of("restart"), List.of("logs"), "RESTART_APP", "evidence", anomalyId, "test-model", Instant.now());
    }

    private static AnomalyResponse anomaly(UUID id) {
        return new AnomalyResponse(id, "e1", "acme", "payments-service", 12, 10, true, "[]", Instant.now());
    }

    @Test
    void incidentsRequireAuthentication() throws Exception {
        mvc.perform(get("/incidents")).andExpect(status().isUnauthorized());
    }

    @Test
    void incidentsCanBeFilteredByAppName() throws Exception {
        when(investigations.recent("payments-service", 10)).thenReturn(List.of(investigation(UUID.randomUUID(), UUID.randomUUID())));

        mvc.perform(get("/incidents").param("app_name", "payments-service").param("limit", "10").with(viewer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].rootCause").value("pool exhausted"));
    }

    @Test
    void incidentDetailCombinesInvestigationAnomalyAndRemediations() throws Exception {
        UUID id = UUID.randomUUID();
        UUID anomalyId = UUID.randomUUID();
        when(investigations.get(id)).thenReturn(Optional.of(investigation(id, anomalyId)));
        when(anomalies.get(anomalyId)).thenReturn(Optional.of(anomaly(anomalyId)));
        when(remediations.forInvestigation(id)).thenReturn(List.of(new RemediationResponse(UUID.randomUUID(), id, "acme",
                "payments-service", RemediationAction.RESTART_APP, RemediationStatus.PROPOSED, "restart", Instant.now(),
                null, null, null, null)));

        mvc.perform(get("/incidents/{incident-id}", id).with(viewer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.investigation.id").value(id.toString()))
                .andExpect(jsonPath("$.anomaly.major").value(true))
                .andExpect(jsonPath("$.remediations[0].status").value("PROPOSED"));
    }

    @Test
    void unknownIncidentIsNotFound() throws Exception {
        UUID id = UUID.randomUUID();
        when(investigations.get(id)).thenReturn(Optional.empty());

        mvc.perform(get("/incidents/{incident-id}", id).with(viewer())).andExpect(status().isNotFound());
    }

    @Test
    void anomaliesAreListedWithTheAppNameFilter() throws Exception {
        when(anomalies.recent("payments-service", 50)).thenReturn(List.of(anomaly(UUID.randomUUID())));

        mvc.perform(get("/anomalies").param("app_name", "payments-service").with(viewer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].errorCount").value(12));
    }

    @Test
    void frontEndOriginIsAllowedByCors() throws Exception {
        mvc.perform(options("/incidents")
                        .header("Origin", "http://localhost:3000")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"));
    }
}
