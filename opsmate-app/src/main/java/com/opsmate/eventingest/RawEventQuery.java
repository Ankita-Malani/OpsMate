package com.opsmate.eventingest;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Public read side of the raw-event store, used by the SBA connector. */
@Service
@RequiredArgsConstructor
public class RawEventQuery {

    private final RawEventRepository repository;
    private final ObjectMapper mapper;

    /** Sum of the exception counts SBA reported for this app since the given instant. */
    @Transactional(readOnly = true)
    public long errorDeltaSince(String appName, Instant since) {
        return repository.sumErrorDelta(appName, since);
    }

    /** Recent (already redacted) sample lines carried by the events, newest first. */
    @Transactional(readOnly = true)
    public List<Sample> recentSamples(String appName, Instant since, int limit) {
        List<Sample> out = new ArrayList<>();
        for (RawEvent e : repository.findTop20ByAppNameAndReceivedAtAfterOrderByReceivedAtDesc(appName, since)) {
            try {
                JsonNode samples = mapper.readTree(e.getPayload()).path("samples");
                for (JsonNode s : samples) {
                    if (out.size() >= limit) {
                        return out;
                    }
                    out.add(new Sample(e.getReceivedAt(), s.asText()));
                }
            } catch (Exception ignored) {
                // a malformed stored payload must not break anomaly evaluation
            }
        }
        return out;
    }

    public record Sample(Instant time, String message) {
    }
}
