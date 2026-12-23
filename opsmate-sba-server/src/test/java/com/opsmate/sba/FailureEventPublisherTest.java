package com.opsmate.sba;

import tools.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FailureEventPublisherTest {

    @Test
    void messageCarriesTheContractOpsMateConsumes() {
        Map<String, Object> m = FailureEventPublisher.message("payments-service", "i-1", "EXCEPTIONS", 4,
                List.of("ERROR boom"), Map.of("source", "logback.events"));

        assertThat(m).containsEntry("appName", "payments-service").containsEntry("instanceId", "i-1")
                .containsEntry("status", "EXCEPTIONS").containsEntry("errorDelta", 4L)
                .containsEntry("samples", List.of("ERROR boom")).containsKeys("eventId", "timestamp", "details");
    }

    @Test
    void nullSamplesAndDetailsBecomeEmptyCollections() {
        Map<String, Object> m = FailureEventPublisher.message("a", "i", "DOWN", 0, null, null);

        assertThat(m).containsEntry("samples", List.of()).containsEntry("details", Map.of());
    }

    @Test
    @SuppressWarnings("unchecked")
    void publishSendsJsonKeyedByAppNameToTheConfiguredTopic() {
        KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.<SendResult<String, String>>completedFuture(null));
        var publisher = new FailureEventPublisher(kafka, new ObjectMapper(), "opsmate.app-failure");

        publisher.publish("payments-service", "i-1", "DOWN", 0, List.of(), Map.of());

        var json = ArgumentCaptor.forClass(String.class);
        verify(kafka).send(eq("opsmate.app-failure"),
                eq("payments-service"), json.capture());
        assertThat(json.getValue()).contains("\"appName\":\"payments-service\"").contains("\"status\":\"DOWN\"");
    }
}
