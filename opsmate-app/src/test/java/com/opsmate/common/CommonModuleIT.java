package com.opsmate.common;

import com.opsmate.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.ApplicationModuleTest.BootstrapMode;
import org.springframework.test.web.servlet.MockMvc;

import static com.opsmate.support.TestData.admin;
import static com.opsmate.support.TestData.approver;
import static com.opsmate.support.TestData.viewer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The shared module: security rules and the redactor bean. The business controllers live in other modules, so
 * "authorized" is observed as 404 (the request passed security but no handler exists in this isolated module).
 */
@ApplicationModuleTest(mode = BootstrapMode.STANDALONE)
@AutoConfigureMockMvc
class CommonModuleIT extends PostgresIntegrationTest {

    private static final String DECISION_PATH = "/remediations/00000000-0000-0000-0000-000000000001/decision";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SecretRedactor redactor;

    @Test
    void anonymousCallersAreRejected() throws Exception {
        mvc.perform(get("/incidents")).andExpect(status().isUnauthorized());
        mvc.perform(get("/registrations")).andExpect(status().isUnauthorized());
    }

    @Test
    void healthProbeIsPublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void viewerMayReadButNotDecide() throws Exception {
        mvc.perform(get("/incidents").with(viewer())).andExpect(status().isNotFound());
        mvc.perform(put(DECISION_PATH).with(viewer())).andExpect(status().isForbidden());
    }

    @Test
    void approverPassesSecurityOnTheDecisionEndpoint() throws Exception {
        mvc.perform(put(DECISION_PATH).with(approver())).andExpect(status().isNotFound());
    }

    @Test
    void viewerCannotWriteRegistrations() throws Exception {
        mvc.perform(get("/registrations").with(viewer())).andExpect(status().isNotFound());
        mvc.perform(put("/registrations/x").with(viewer())).andExpect(status().isForbidden());
    }

    @Test
    void unknownPathsAreDeniedEvenForAdmin() throws Exception {
        mvc.perform(get("/something-else").with(admin())).andExpect(status().isForbidden());
    }

    @Test
    void openApiDocumentIsAvailableToViewers() throws Exception {
        mvc.perform(get("/v3/api-docs").with(viewer())).andExpect(status().isOk());
    }

    @Test
    void redactorBeanStripsSecrets() {
        assertThat(redactor.redact("token=abc123 mail me at a@b.io")).doesNotContain("abc123").doesNotContain("a@b.io");
    }
}
