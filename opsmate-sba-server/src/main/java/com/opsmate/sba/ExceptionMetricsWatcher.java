package com.opsmate.sba;

import tools.jackson.databind.JsonNode;
import de.codecentric.boot.admin.server.domain.entities.Instance;
import de.codecentric.boot.admin.server.domain.entities.InstanceRepository;
import de.codecentric.boot.admin.server.web.client.InstanceWebClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Function failures: exceptions do not change an instance's health, so SBA would never notice them.
 * This watcher polls each instance's logback.events{level=error} counter (SBA already proxies the
 * actuator), tracks the delta since the last poll, and publishes an EXCEPTIONS event once enough
 * errors have accumulated. A per-instance minimum interval keeps a noisy app from flooding Kafka.
 *
 * The decision "is this major?" is NOT made here - OpsMate's anomaly detection compares counts
 * (across SBA, Splunk, Cloud Foundry) against the tenant's configured threshold.
 */
@Slf4j
@Component
public class ExceptionMetricsWatcher {

    private final InstanceRepository instances;
    private final InstanceWebClient webClient;
    private final FailureEventPublisher publisher;
    private final long minDelta;
    private final Duration minInterval;
    private final int maxSamples;
    private final boolean enabled;

    private final Map<String, State> states = new ConcurrentHashMap<>();

    private static final class State {
        double lastCount = -1;
        long pending;
        Instant lastPublish = Instant.EPOCH;
    }

    public ExceptionMetricsWatcher(InstanceRepository instances, InstanceWebClient.Builder builder,
                                   FailureEventPublisher publisher,
                                   @Value("${opsmate.exception-watch.enabled:true}") boolean enabled,
                                   @Value("${opsmate.exception-watch.min-delta:1}") long minDelta,
                                   @Value("${opsmate.exception-watch.min-interval-seconds:30}") long minIntervalSeconds,
                                   @Value("${opsmate.exception-watch.max-samples:20}") int maxSamples) {
        this.instances = instances;
        this.webClient = builder.build();
        this.publisher = publisher;
        this.enabled = enabled;
        this.minDelta = minDelta;
        this.minInterval = Duration.ofSeconds(minIntervalSeconds);
        this.maxSamples = maxSamples;
    }

    @Scheduled(fixedDelayString = "${opsmate.exception-watch.poll-interval-ms:15000}",
               initialDelayString = "${opsmate.exception-watch.initial-delay-ms:20000}")
    public void poll() {
        if (!enabled) {
            return;
        }
        instances.findAll()
                .filter(i -> i.getStatusInfo().isUp() && i.getRegistration().getManagementUrl() != null)
                .flatMap(i -> check(i).onErrorResume(e -> {
                    log.debug("Exception poll failed for {}: {}", i.getRegistration().getName(), e.toString());
                    return Mono.empty();
                }), 8)
                .blockLast(Duration.ofSeconds(60));
    }

    private Mono<Void> check(Instance instance) {
        String base = instance.getRegistration().getManagementUrl();
        URI uri = URI.create(base + "/metrics/logback.events?tag=level:error");
        return webClient.instance(instance).get().uri(uri).retrieve().bodyToMono(JsonNode.class)
                .flatMap(body -> {
                    double count = extractCount(body);
                    publishIfErrorsIncreased(instance, count);
                    return Mono.<Void>empty();
                });
    }

    static double extractCount(JsonNode body) {
        for (JsonNode m : body.path("measurements")) {
            if ("COUNT".equalsIgnoreCase(m.path("statistic").asText())) {
                return m.path("value").asDouble(0);
            }
        }
        return 0;
    }

    private void publishIfErrorsIncreased(Instance instance, double count) {
        String key = instance.getId().getValue();
        State s = states.computeIfAbsent(key, k -> new State());
        synchronized (s) {
            if (s.lastCount < 0 || count < s.lastCount) {
                // first sight, or the app restarted (counter reset): re-baseline, no event
                s.lastCount = count;
                return;
            }
            s.pending += (long) (count - s.lastCount);
            s.lastCount = count;
            if (s.pending >= minDelta && Instant.now().isAfter(s.lastPublish.plus(minInterval))) {
                long delta = s.pending;
                s.pending = 0;
                s.lastPublish = Instant.now();
                publisher.publish(instance.getRegistration().getName(), key, "EXCEPTIONS", delta,
                        tailErrors(instance), Map.of("source", "logback.events"));
            }
        }
    }

    /** Best effort: last ERROR lines of the instance's /logfile (needs logging.file.name on the app). */
    private List<String> tailErrors(Instance instance) {
        try {
            URI uri = URI.create(instance.getRegistration().getManagementUrl() + "/logfile");
            String tail = webClient.instance(instance).get().uri(uri)
                    .header(HttpHeaders.RANGE, "bytes=-16384")
                    .retrieve().bodyToMono(String.class)
                    .block(Duration.ofSeconds(5));
            if (tail == null) {
                return List.of();
            }
            List<String> out = new ArrayList<>();
            String[] lines = tail.split("\\R");
            for (int i = lines.length - 1; i >= 0 && out.size() < maxSamples; i--) {
                String l = lines[i];
                if (l.contains(" ERROR ") || l.contains("Exception")) {
                    out.add(l.length() > 500 ? l.substring(0, 500) : l);
                }
            }
            return out;
        } catch (Exception e) {
            return List.of();
        }
    }
}
