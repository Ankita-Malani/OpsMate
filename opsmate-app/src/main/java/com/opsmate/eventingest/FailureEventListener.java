package com.opsmate.eventingest;

import static com.opsmate.common.OpsmateConstant.INGEST_MAX_SAMPLE_CHARS;
import static com.opsmate.common.OpsmateConstant.INGEST_MAX_SAMPLES;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import com.opsmate.common.SecretRedactor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Only module that talks to Kafka. Consumes SBA failure events, de-duplicates by eventId, redacts secrets from
 * the sample lines, stores the raw event and hands off to the rest of the app via a Spring event.
 * A message that cannot be processed is retried 3x and then parked on "<topic>.DLT" (see KafkaErrorConfig).
 */
@Slf4j
@Component
@RequiredArgsConstructor
class FailureEventListener {


    private final RawEventRepository repository;
    private final ApplicationEventPublisher events;
    private final ObjectMapper mapper;
    private final SecretRedactor redactor;

    @KafkaListener(topics = "${opsmate.topic}", groupId = "${spring.kafka.consumer.group-id}")
    @Transactional
    void ingestFailureEvent(String json) throws Exception {
        JsonNode n = mapper.readTree(json);
        String eventId = n.path("eventId").asText(null);
        String appName = n.path("appName").asText(null);
        if (eventId == null || appName == null) {
            log.warn("Dropping malformed failure event (no eventId/appName)");
            return;
        }
        if (repository.existsByEventId(eventId)) {
            log.debug("Duplicate event {} ignored", eventId);
            return;
        }

        // Never persist raw log lines: redact first, cap count and length.
        ObjectNode clean = ((ObjectNode) n).deepCopy();
        ArrayNode samples = mapper.createArrayNode();
        for (JsonNode s : n.path("samples")) {
            if (samples.size() >= INGEST_MAX_SAMPLES) {
                break;
            }
            String line = redactor.redact(s.asText());
            samples.add(line.length() > INGEST_MAX_SAMPLE_CHARS ? line.substring(0, INGEST_MAX_SAMPLE_CHARS) : line);
        }
        clean.set("samples", samples);

        repository.save(RawEvent.builder()
                .eventId(eventId)
                .appName(appName)
                .errorDelta(Math.max(0, n.path("errorDelta").asLong(0)))
                .payload(mapper.writeValueAsString(clean))
                .build());

        events.publishEvent(new FailureReceived(eventId, appName, n.path("status").asText("")));
    }
}
