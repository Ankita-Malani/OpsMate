package com.opsmate.remediation;

import com.opsmate.analysis.InvestigationCompleted;
import com.opsmate.analysis.InvestigationResult;
import com.opsmate.support.PostgresIntegrationTest;
import com.opsmate.tenantregistry.RegistrationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.ApplicationModuleTest.BootstrapMode;
import org.springframework.modulith.test.Scenario;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static com.opsmate.support.TestData.admin;
import static com.opsmate.support.TestData.approver;
import static com.opsmate.support.TestData.uniqueApp;
import static com.opsmate.support.TestData.uniqueTenant;
import static com.opsmate.support.TestData.viewer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ApplicationModuleTest(mode = BootstrapMode.STANDALONE, extraIncludes = "common")
@AutoConfigureMockMvc
class RemediationModuleIT extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private RemediationService service;
    @Autowired
    private RemediationRepository repository;
    @MockitoBean
    private RegistrationService registrations;

    private static InvestigationCompleted completed(String app, String proposedAction) {
        return new InvestigationCompleted(UUID.randomUUID(), uniqueTenant(), app, 12,
                new InvestigationResult("pool exhausted", "HIGH", List.of("restart"), List.of("logs"), proposedAction));
    }

    private Remediation proposed(String app) {
        var r = new Remediation();
        r.setInvestigationId(UUID.randomUUID());
        r.setTenantId(uniqueTenant());
        r.setAppName(app);
        r.setAction(RemediationAction.RESTART_APP);
        r.setDescription("restart " + app);
        return repository.save(r);
    }

    private ResultActions decide(UUID id, RequestPostProcessor caller, String body) throws Exception {
        return mvc.perform(put("/remediations/{remediation-id}/decision", id).with(caller)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void restartProposalFromAnInvestigationIsStoredAsProposed(Scenario scenario) {
        String app = uniqueApp("restart");

        scenario.publish(completed(app, "RESTART_APP"))
                .andWaitForStateChange(() -> service.list(RemediationStatus.PROPOSED).stream()
                        .filter(r -> r.appName().equals(app)).toList(), list -> !list.isEmpty())
                .andVerify(list -> assertThat(list).singleElement().satisfies(r -> {
                    assertThat(r.action()).isEqualTo(RemediationAction.RESTART_APP);
                    assertThat(r.decidedBy()).isNull();
                }));
    }

    @Test
    void noneAndUnknownActionsCreateNothing(Scenario scenario) {
        String app = uniqueApp("noop");

        scenario.publish(completed(app, "NONE")).andWaitForEventOfType(InvestigationCompleted.class)
                .matching(e -> e.appName().equals(app)).toArrive();
        scenario.publish(completed(app, "FORMAT_DISK")).andWaitForEventOfType(InvestigationCompleted.class)
                .matching(e -> e.appName().equals(app)).toArrive();

        await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(service.list(null).stream().filter(r -> r.appName().equals(app))).isEmpty());
    }

    @Test
    void approverDecisionExecutesTheRemediationInDryRun() throws Exception {
        var r = proposed(uniqueApp("approve"));

        decide(r.getId(), approver(), "{\"decision\":\"APPROVED\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.decidedBy").value("approver"))
                .andExpect(jsonPath("$.result", startsWith("DRY-RUN")));
    }

    @Test
    void rejectionNeverExecutes() throws Exception {
        var r = proposed(uniqueApp("reject"));

        decide(r.getId(), admin(), "{\"decision\":\"REJECTED\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.executedAt").doesNotExist());
    }

    @Test
    void viewerCannotDecide() throws Exception {
        var r = proposed(uniqueApp("viewer"));
        decide(r.getId(), viewer(), "{\"decision\":\"APPROVED\"}").andExpect(status().isForbidden());
    }

    @Test
    void aSecondDecisionIsAConflict() throws Exception {
        var r = proposed(uniqueApp("twice"));
        decide(r.getId(), approver(), "{\"decision\":\"REJECTED\"}").andExpect(status().isOk());
        decide(r.getId(), approver(), "{\"decision\":\"APPROVED\"}").andExpect(status().isConflict());
    }

    @Test
    void unknownRemediationIsNotFound() throws Exception {
        decide(UUID.randomUUID(), approver(), "{\"decision\":\"APPROVED\"}").andExpect(status().isNotFound());
        mvc.perform(get("/remediations/{remediation-id}", UUID.randomUUID()).with(viewer())).andExpect(status().isNotFound());
    }

    @Test
    void invalidDecisionBodyIsABadRequest() throws Exception {
        var r = proposed(uniqueApp("badbody"));
        decide(r.getId(), approver(), "{}").andExpect(status().isBadRequest());
        decide(r.getId(), approver(), "{\"decision\":\"MAYBE\"}").andExpect(status().isBadRequest());
    }

    @Test
    void viewerCanListByStatusAndReadOne() throws Exception {
        var r = proposed(uniqueApp("list"));

        mvc.perform(get("/remediations").param("status", "PROPOSED").with(viewer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '%s')].appName".formatted(r.getId())).value(r.getAppName()));
        mvc.perform(get("/remediations/{remediation-id}", r.getId()).with(viewer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROPOSED"));
    }
}
