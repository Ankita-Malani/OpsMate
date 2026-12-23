package com.opsmate;

import tools.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import com.opsmate.support.PostgresIntegrationTest;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.kafka.KafkaContainer;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.opsmate.support.TestData.admin;
import static com.opsmate.support.TestData.approver;
import static com.opsmate.support.TestData.registration;
import static com.opsmate.support.TestData.uniqueApp;
import static com.opsmate.support.TestData.uniqueTenant;
import static com.opsmate.support.TestData.viewer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Whole pipeline in one JVM against real PostgreSQL + Kafka containers (LLM mocked by the "local" profile):
 * REST registration -> Kafka failure event -> anomaly -> investigation -> proposed remediation -> human approval.
 */
@SpringBootTest(properties = "spring.kafka.listener.auto-startup=true")
@AutoConfigureMockMvc
class OpsMateFlowIT extends PostgresIntegrationTest {

    private static final String TOPIC = "opsmate.app-failure";
    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.8.0");

    static {
        KAFKA.start();
    }

    @DynamicPropertySource
    static void kafka(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper mapper;
    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Test
    void failureEventEndsInAnApprovedRemediation() throws Exception {
        String app = uniqueApp("flow");
        mvc.perform(post("/registrations").with(admin()).contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(registration(uniqueTenant(), app, 3, List.of("DEMO")))))
                .andExpect(status().isCreated());

        kafka.send(TOPIC, app, mapper.writeValueAsString(Map.of(
                "eventId", UUID.randomUUID().toString(), "appName", app, "instanceId", "i-1", "status", "EXCEPTIONS",
                "errorDelta", 6, "samples", List.of("ERROR HikariPool timeout"), "timestamp", Instant.now().toString())));

        String incidents = await().atMost(Duration.ofSeconds(90)).pollInterval(Duration.ofSeconds(1))
                .until(() -> body("/incidents?app_name=" + app), json -> !json.equals("[]"));
        assertThat(JsonPath.<String>read(incidents, "$[0].appName")).isEqualTo(app);

        String proposed = await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofSeconds(1))
                .until(() -> body("/remediations?status=PROPOSED"), json -> hasRemediationFor(json, app));
        String remediationId = JsonPath.<List<String>>read(proposed, "$[?(@.appName == '" + app + "')].id").get(0);

        mvc.perform(put("/remediations/{remediation-id}/decision", remediationId).with(approver())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"APPROVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCEEDED"));
    }

    @Test
    void poisonMessageIsParkedOnTheDeadLetterTopic() {
        String garbage = "not-json-" + UUID.randomUUID();
        kafka.send(TOPIC, "poison", garbage);

        try (var consumer = new KafkaConsumer<String, String>(Map.<String, Object>of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "dlt-reader-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class))) {
            consumer.subscribe(List.of(TOPIC + ".DLT"));
            await().atMost(Duration.ofSeconds(60)).until(() -> {
                for (var record : consumer.poll(Duration.ofMillis(500))) {
                    if (garbage.equals(record.value())) {
                        return true;
                    }
                }
                return false;
            });
        }
    }

    private String body(String uri) throws Exception {
        return mvc.perform(get(uri).with(viewer())).andReturn().getResponse().getContentAsString();
    }

    private static boolean hasRemediationFor(String json, String app) {
        return !JsonPath.<List<String>>read(json, "$[?(@.appName == '" + app + "')].id").isEmpty();
    }
}
