package com.opsmate.eventingest;

import com.opsmate.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.ApplicationModuleTest.BootstrapMode;
import org.springframework.modulith.test.PublishedEvents;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static com.opsmate.support.TestData.uniqueApp;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ApplicationModuleTest(mode = BootstrapMode.STANDALONE, extraIncludes = "common")
class EventIngestModuleIT extends PostgresIntegrationTest {

    @Autowired
    private FailureEventListener listener;
    @Autowired
    private RawEventRepository repository;
    @Autowired
    private RawEventQuery query;
    @Autowired
    private RawEventRetention retention;

    private static String event(String eventId, String app, String status, long errorDelta, String sample) {
        return """
                {"eventId":"%s","appName":"%s","instanceId":"i-1","status":"%s","errorDelta":%d,
                 "samples":["%s"],"timestamp":"%s"}
                """.formatted(eventId, app, status, errorDelta, sample, Instant.now());
    }

    @Test
    void validEventIsStoredRedactedAndAnnounced(PublishedEvents events) throws Exception {
        String app = uniqueApp("ingest");
        String id = UUID.randomUUID().toString();

        listener.ingestFailureEvent(event(id, app, "EXCEPTIONS", 4, "ERROR boom token=abc123 user jane@example.com"));

        assertThat(repository.existsByEventId(id)).isTrue();
        assertThat(events.ofType(FailureReceived.class).matching(FailureReceived::eventId, v -> v.equals(id))).hasSize(1);
        assertThat(events.ofType(FailureReceived.class).matching(FailureReceived::appName, v -> v.equals(app)).iterator().next().status())
                .isEqualTo("EXCEPTIONS");
        var samples = query.recentSamples(app, Instant.now().minus(Duration.ofHours(1)), 10);
        assertThat(samples).hasSize(1);
        assertThat(samples.get(0).message()).contains("ERROR boom").doesNotContain("abc123").doesNotContain("jane@example.com");
    }

    @Test
    void duplicateEventIdIsIgnored(PublishedEvents events) throws Exception {
        String app = uniqueApp("dupe");
        String id = UUID.randomUUID().toString();

        listener.ingestFailureEvent(event(id, app, "EXCEPTIONS", 2, "ERROR a"));
        listener.ingestFailureEvent(event(id, app, "EXCEPTIONS", 2, "ERROR a"));

        assertThat(query.errorDeltaSince(app, Instant.now().minus(Duration.ofHours(1)))).isEqualTo(2);
        assertThat(events.ofType(FailureReceived.class).matching(FailureReceived::eventId, v -> v.equals(id))).hasSize(1);
    }

    @Test
    void eventWithoutAppNameIsDroppedWithoutError(PublishedEvents events) throws Exception {
        String id = UUID.randomUUID().toString();

        listener.ingestFailureEvent("{\"eventId\":\"" + id + "\",\"status\":\"DOWN\"}");

        assertThat(repository.existsByEventId(id)).isFalse();
        assertThat(events.ofType(FailureReceived.class).matching(FailureReceived::eventId, v -> v.equals(id))).isEmpty();
    }

    @Test
    void unparsableMessageFailsSoTheKafkaErrorHandlerCanParkItOnTheDlt() {
        assertThatThrownBy(() -> listener.ingestFailureEvent("this is not json")).isInstanceOf(Exception.class);
    }

    @Test
    void errorDeltasAreSummedPerAppAndWindow() throws Exception {
        String app = uniqueApp("sum");
        listener.ingestFailureEvent(event(UUID.randomUUID().toString(), app, "EXCEPTIONS", 3, "ERROR one"));
        listener.ingestFailureEvent(event(UUID.randomUUID().toString(), app, "EXCEPTIONS", 5, "ERROR two"));
        listener.ingestFailureEvent(event(UUID.randomUUID().toString(), uniqueApp("other"), "EXCEPTIONS", 100, "ERROR other app"));

        assertThat(query.errorDeltaSince(app, Instant.now().minus(Duration.ofHours(1)))).isEqualTo(8);
        assertThat(query.errorDeltaSince(app, Instant.now().plusSeconds(60))).isZero();
    }

    @Test
    void negativeErrorDeltaIsClampedToZero() throws Exception {
        String app = uniqueApp("neg");
        listener.ingestFailureEvent(event(UUID.randomUUID().toString(), app, "EXCEPTIONS", -7, "ERROR x"));
        assertThat(query.errorDeltaSince(app, Instant.now().minus(Duration.ofHours(1)))).isZero();
    }

    @Test
    void retentionPurgesOnlyEventsOlderThanTheConfiguredDays() {
        var old = new RawEvent();
        old.setEventId(UUID.randomUUID().toString());
        old.setAppName(uniqueApp("old"));
        old.setPayload("{}");
        old.setReceivedAt(Instant.now().minus(Duration.ofDays(30)));
        var fresh = new RawEvent();
        fresh.setEventId(UUID.randomUUID().toString());
        fresh.setAppName(uniqueApp("fresh"));
        fresh.setPayload("{}");
        repository.save(old);
        repository.save(fresh);

        retention.purge();

        assertThat(repository.existsByEventId(old.getEventId())).isFalse();
        assertThat(repository.existsByEventId(fresh.getEventId())).isTrue();
    }
}
