package com.opsmate.knowledge;

import com.opsmate.support.PostgresIntegrationTest;
import com.opsmate.tenantregistry.AppRegistered;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.ApplicationModuleTest.BootstrapMode;
import org.springframework.modulith.test.Scenario;

import java.util.List;
import java.util.UUID;

import static com.opsmate.support.TestData.uniqueApp;
import static com.opsmate.support.TestData.uniqueTenant;
import static org.assertj.core.api.Assertions.assertThat;

/** RAG layer on the real pgvector store (hashed local embeddings, so no LLM account is needed). */
@ApplicationModuleTest(mode = BootstrapMode.STANDALONE, extraIncludes = "common")
class KnowledgeModuleIT extends PostgresIntegrationTest {

    @Autowired
    private KnowledgeService knowledge;

    @Test
    void ingestedTextIsFoundForTheSameTenantAndApp() {
        String tenant = uniqueTenant();
        String app = uniqueApp("rag");
        knowledge.ingest(tenant, app, "runbook", "rb-1", "Restart the connection pool when HikariPool timeouts appear");

        List<String> hits = knowledge.search(tenant, app, "HikariPool timeouts", 3);

        assertThat(hits).singleElement().asString().contains("connection pool");
    }

    @Test
    void searchNeverCrossesTenantOrAppBoundaries() {
        String tenant = uniqueTenant();
        String app = uniqueApp("iso");
        knowledge.ingest(tenant, app, "runbook", "rb-2", "Secret internal runbook of tenant one");

        assertThat(knowledge.search(uniqueTenant(), app, "runbook", 5)).isEmpty();
        assertThat(knowledge.search(tenant, uniqueApp("other"), "runbook", 5)).isEmpty();
    }

    @Test
    void secretsAreRedactedBeforeStorage() {
        String tenant = uniqueTenant();
        String app = uniqueApp("redact");
        knowledge.ingest(tenant, app, "logs", "l-1", "login failed password=hunter2 for jane@example.com");

        assertThat(knowledge.search(tenant, app, "login failed", 3))
                .singleElement().asString().doesNotContain("hunter2").doesNotContain("jane@example.com");
    }

    @Test
    void registeringAnAppBootstrapsItsKnowledge(Scenario scenario) {
        String tenant = uniqueTenant();
        String app = uniqueApp("boot");

        scenario.publish(new AppRegistered(UUID.randomUUID(), tenant, app, "SBA,SPLUNK"))
                .andWaitForStateChange(() -> knowledge.search(tenant, app, "registered", 3), hits -> !hits.isEmpty())
                .andVerify(hits -> assertThat(hits).singleElement().asString().contains(app).contains("SBA,SPLUNK"));
    }
}
