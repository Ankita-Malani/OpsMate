package com.opsmate.appdatasource;

import static com.opsmate.common.OpsmateConstant.SPLUNK_MAX_SAMPLES;
import static com.opsmate.common.OpsmateConstant.LLM_SAMPLE_LIMIT;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.opsmate.common.ErrorSample;
import com.opsmate.common.ErrorStats;
import com.opsmate.tenantregistry.AppRegistration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Windowed error count + sample lines from Splunk (search/jobs/export, newline-delimited JSON).
 * Enabled only when opsmate.splunk.url is set. Query is built from the app's splunkIndex.
 */
@Component
@ConditionalOnProperty("opsmate.splunk.url")
class SplunkConnector implements LogSourceConnector {


    private final RestClient splunk;
    private final ObjectMapper mapper;

    SplunkConnector(@Value("${opsmate.splunk.url}") String url,
                    @Value("${opsmate.splunk.token:}") String token,
                    RestClient.Builder builder, ObjectMapper mapper) {
        this.splunk = builder.baseUrl(url).defaultHeader("Authorization", "Bearer " + token).build();
        this.mapper = mapper;
    }

    @Override
    public String name() {
        return "SPLUNK";
    }

    @Override
    public ErrorStats fetch(AppRegistration app, Duration window) {
        if (app.getSplunkIndex() == null || app.getSplunkIndex().isBlank()) {
            return ErrorStats.empty(name());
        }
        // index comes from our own registration table; still strip anything unexpected
        String index = app.getSplunkIndex().replaceAll("[^A-Za-z0-9_\\-]", "");
        String spl = "search index=%s (log_level=ERROR OR level=ERROR) earliest=-%dm | head %d | table _time _raw"
                .formatted(index, window.toMinutes(), SPLUNK_MAX_SAMPLES);
        var form = new LinkedMultiValueMap<String, String>();
        form.add("search", spl);
        form.add("output_mode", "json");

        String body = splunk.post().uri("/services/search/jobs/export")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form).retrieve().body(String.class);

        List<ErrorSample> samples = new ArrayList<>();
        long count = 0;
        if (body != null) {
            for (String line : body.split("\n")) {
                if (line.isBlank()) continue;
                try {
                    JsonNode result = mapper.readTree(line).path("result");
                    if (result.isMissingNode()) continue;
                    count++;
                    if (samples.size() < LLM_SAMPLE_LIMIT) {
                        samples.add(new ErrorSample(name(), Instant.parse(result.path("_time").asText()),
                                result.path("_raw").asText()));
                    }
                } catch (Exception ignored) {
                    // skip unparsable preview lines
                }
            }
        }
        return new ErrorStats(name(), count, samples);
    }
}
