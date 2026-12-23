package com.opsmate.sba;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Single place that builds and publishes the failure event OpsMate consumes.
 *
 * Event shape (JSON, keyed by appName):
 * {eventId, appName, instanceId, status, errorDelta, samples[], timestamp, details}
 *   status = DOWN | OFFLINE | OUT_OF_SERVICE  (environment / deployment failures: health changed)
 *          | EXCEPTIONS                        (function failures: error-log count grew while health stayed UP)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FailureEventPublisher {

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper mapper;
    @Value("${opsmate.topic:opsmate.app-failure}")
    private final String topic;

    public void publish(String appName, String instanceId, String status, long errorDelta,
                        List<String> samples, Map<String, Object> details) {
        try {
            String json = mapper.writeValueAsString(message(appName, instanceId, status, errorDelta, samples, details));
            // key = appName -> all events of one app land on one partition (ordering)
            kafka.send(topic, appName, json).whenComplete((r, ex) -> {
                if (ex != null) {
                    log.error("Kafka publish failed for {} ({})", appName, status, ex);
                } else {
                    log.info("Published {} event for {} (errorDelta={})", status, appName, errorDelta);
                }
            });
        } catch (JacksonException e) {
            log.error("Could not serialize failure event for {}", appName, e);
        }
    }

    static Map<String, Object> message(String appName, String instanceId, String status, long errorDelta,
                                       List<String> samples, Map<String, Object> details) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("eventId", UUID.randomUUID().toString());
        message.put("appName", appName);
        message.put("instanceId", instanceId);
        message.put("status", status);
        message.put("errorDelta", errorDelta);
        message.put("samples", samples == null ? List.of() : samples);
        message.put("timestamp", Instant.now().toString());
        message.put("details", details == null ? Map.of() : details);
        return message;
    }
}
