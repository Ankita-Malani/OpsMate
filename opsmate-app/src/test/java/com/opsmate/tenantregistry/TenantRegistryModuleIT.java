package com.opsmate.tenantregistry;

import tools.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import com.opsmate.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.ApplicationModuleTest.BootstrapMode;
import org.springframework.modulith.test.PublishedEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.Map;

import static com.opsmate.support.TestData.admin;
import static com.opsmate.support.TestData.registration;
import static com.opsmate.support.TestData.tenantAdminOfAcme;
import static com.opsmate.support.TestData.uniqueApp;
import static com.opsmate.support.TestData.uniqueTenant;
import static com.opsmate.support.TestData.viewer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ApplicationModuleTest(mode = BootstrapMode.STANDALONE, extraIncludes = "common")
@AutoConfigureMockMvc
class TenantRegistryModuleIT extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper mapper;
    @Autowired
    private JdbcTemplate jdbc;

    private ResultActions register(RequestPostProcessor caller, String tenant, String app, int threshold) throws Exception {
        return mvc.perform(post("/registrations").with(caller).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(registration(tenant, app, threshold, List.of("SBA")))));
    }

    private String registerAndGetId(String tenant, String app) throws Exception {
        String body = register(admin(), tenant, app, 5).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private ResultActions patchRegistration(String id, Map<String, Object> body) throws Exception {
        return mvc.perform(patch("/registrations/{registration-id}", id).with(admin())
                .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body)));
    }

    @Test
    void registerCreatesTheResourceAndPublishesAppRegistered(PublishedEvents events) throws Exception {
        String app = uniqueApp("pay");

        register(admin(), "acme", app, 5)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/registrations/")))
                .andExpect(jsonPath("$.appName").value(app))
                .andExpect(jsonPath("$.sources[0]").value("SBA"))
                .andExpect(jsonPath("$.active").value(true));

        assertThat(events.ofType(AppRegistered.class).matching(AppRegistered::appName, v -> v.equals(app))).hasSize(1);
    }

    @Test
    void duplicateAppNameIsAConflict() throws Exception {
        String app = uniqueApp("dup");
        register(admin(), "acme", app, 5).andExpect(status().isCreated());
        register(admin(), "globex", app, 5).andExpect(status().isConflict());
    }

    @Test
    void invalidBodyIsABadRequestWithFieldErrors() throws Exception {
        mvc.perform(post("/registrations").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":\"Bad Tenant\",\"appName\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.tenantId").exists());
    }

    @Test
    void viewerCannotRegister() throws Exception {
        register(viewer(), "acme", uniqueApp("nope"), 5).andExpect(status().isForbidden());
    }

    @Test
    void tenantAdminIsConfinedToOwnTenant() throws Exception {
        register(tenantAdminOfAcme(), "acme", uniqueApp("own"), 5).andExpect(status().isCreated());
        register(tenantAdminOfAcme(), "globex", uniqueApp("foreign"), 5).andExpect(status().isForbidden());
    }

    @Test
    void foreignRegistrationLooksLikeNotFound() throws Exception {
        String id = registerAndGetId("globex", uniqueApp("secret"));
        mvc.perform(get("/registrations/{registration-id}", id).with(tenantAdminOfAcme())).andExpect(status().isNotFound());
        mvc.perform(get("/registrations/{registration-id}", id).with(admin())).andExpect(status().isOk());
    }

    @Test
    void tenantUserCannotListAnotherTenant() throws Exception {
        mvc.perform(get("/registrations").param("tenant_id", "globex").with(tenantAdminOfAcme()))
                .andExpect(status().isForbidden());
    }

    @Test
    void listUsesCursorPagination() throws Exception {
        String tenant = uniqueTenant();
        register(admin(), tenant, uniqueApp("page-a"), 5).andExpect(status().isCreated());
        register(admin(), tenant, uniqueApp("page-b"), 5).andExpect(status().isCreated());
        register(admin(), tenant, uniqueApp("page-c"), 5).andExpect(status().isCreated());

        String first = mvc.perform(get("/registrations").param("tenant_id", tenant).param("limit", "2").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andReturn().getResponse().getContentAsString();
        String cursor = JsonPath.read(first, "$.nextCursor");
        assertThat(cursor).isNotBlank();

        mvc.perform(get("/registrations").param("tenant_id", tenant).param("limit", "2").param("cursor", cursor).with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
    }

    @Test
    void malformedCursorIsUnprocessable() throws Exception {
        mvc.perform(get("/registrations").param("cursor", "***").with(admin())).andExpect(status().isUnprocessableEntity());
    }

    @Test
    void patchWithStaleVersionConflicts() throws Exception {
        String id = registerAndGetId(uniqueTenant(), uniqueApp("lock"));
        patchRegistration(id, Map.of("version", 0, "errorThreshold", 9)).andExpect(status().isOk())
                .andExpect(jsonPath("$.errorThreshold").value(9));
        patchRegistration(id, Map.of("version", 0, "errorThreshold", 12)).andExpect(status().isConflict());
    }

    @Test
    void patchWithoutVersionIsABadRequest() throws Exception {
        String id = registerAndGetId(uniqueTenant(), uniqueApp("nov"));
        patchRegistration(id, Map.of("errorThreshold", 9)).andExpect(status().isBadRequest());
    }

    @Test
    void deactivationThroughPatchPublishesAppDeregistered(PublishedEvents events) throws Exception {
        String app = uniqueApp("stop");
        String id = registerAndGetId(uniqueTenant(), app);

        patchRegistration(id, Map.of("version", 0, "active", false)).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        assertThat(events.ofType(AppDeregistered.class).matching(AppDeregistered::appName, v -> v.equals(app))).hasSize(1);
    }

    @Test
    void auditEntriesRecordCreationAndChange() throws Exception {
        String id = registerAndGetId(uniqueTenant(), uniqueApp("aud"));
        patchRegistration(id, Map.of("version", 0, "errorThreshold", 7)).andExpect(status().isOk());

        mvc.perform(get("/registrations/{registration-id}/audit-entries", id).with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].action").value("UPDATED"))
                .andExpect(jsonPath("$[1].action").value("CREATED"));
    }

    @Test
    void auditTableIsAppendOnly() throws Exception {
        registerAndGetId(uniqueTenant(), uniqueApp("immutable"));

        assertThatThrownBy(() -> jdbc.update("update registration_audit set action = 'TAMPERED'"))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("delete from registration_audit"))
                .hasMessageContaining("append-only");
    }
}
