package com.opsmate.appdatasource;

import static com.opsmate.common.OpsmateConstant.CLOUDFOUNDRY_MAX_LINES;
import static com.opsmate.common.OpsmateConstant.LLM_SAMPLE_LIMIT;
import static com.opsmate.common.OpsmateConstant.ERROR_LINE_PATTERN;

import tools.jackson.databind.JsonNode;
import com.opsmate.common.ErrorSample;
import com.opsmate.common.ErrorStats;
import com.opsmate.tenantregistry.AppRegistration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Error lines from Cloud Foundry application logs via Log Cache:
 *   GET {cf-api}/v3/apps?names={app}                         -> app guid (skipped when registration has cfAppGuid)
 *   GET {log-cache}/api/v1/read/{guid}?start_time=..&envelope_types=LOG&descending=true&limit=1000
 * A line counts as an error when it matches ERROR / FATAL / "Exception". Counts are capped at CLOUDFOUNDRY_MAX_LINES.
 * Enabled only when opsmate.cf.log-cache-url is set. Token = a CF OAuth bearer token (keep it in Key Vault).
 */
@Component
@ConditionalOnProperty("opsmate.cf.log-cache-url")
class CloudFoundryConnector implements LogSourceConnector {


    private final RestClient api;
    private final RestClient logCache;

    CloudFoundryConnector(@Value("${opsmate.cf.api-url:}") String apiUrl,
                          @Value("${opsmate.cf.log-cache-url}") String logCacheUrl,
                          @Value("${opsmate.cf.token:}") String token,
                          RestClient.Builder builder) {
        this.api = apiUrl.isBlank() ? null
                : builder.clone().baseUrl(apiUrl).defaultHeader("Authorization", "Bearer " + token).build();
        this.logCache = builder.clone().baseUrl(logCacheUrl).defaultHeader("Authorization", "Bearer " + token).build();
    }

    @Override
    public String name() {
        return "CLOUDFOUNDRY";
    }

    @Override
    public ErrorStats fetch(AppRegistration app, Duration window) {
        String guid = resolveGuid(app);
        if (guid == null) {
            return ErrorStats.empty(name());
        }
        long startNanos = Instant.now().minus(window).toEpochMilli() * 1_000_000L;
        JsonNode root = logCache.get()
                .uri("/api/v1/read/{g}?start_time={s}&envelope_types=LOG&descending=true&limit={l}",
                        guid, startNanos, CLOUDFOUNDRY_MAX_LINES)
                .retrieve().body(JsonNode.class);

        long count = 0;
        List<ErrorSample> samples = new ArrayList<>();
        if (root != null) {
            for (JsonNode env : root.path("envelopes").path("batch")) {
                JsonNode log = env.path("log");
                String line = new String(Base64.getDecoder().decode(log.path("payload").asText("")),
                        StandardCharsets.UTF_8);
                if (!ERROR_LINE_PATTERN.matcher(line).find()) {
                    continue;
                }
                count++;
                if (samples.size() < LLM_SAMPLE_LIMIT) {
                    long nanos = env.path("timestamp").asLong(0);
                    samples.add(new ErrorSample(name(), Instant.ofEpochSecond(0, nanos), line.strip()));
                }
            }
        }
        return new ErrorStats(name(), count, samples);
    }

    private String resolveGuid(AppRegistration app) {
        if (app.getCfAppGuid() != null && !app.getCfAppGuid().isBlank()) {
            return app.getCfAppGuid();
        }
        if (api == null) {
            return null;
        }
        JsonNode apps = api.get().uri("/v3/apps?names={n}", app.getAppName()).retrieve().body(JsonNode.class);
        JsonNode first = apps == null ? null : apps.path("resources").path(0);
        return first == null || first.isMissingNode() ? null : first.path("guid").asText(null);
    }
}
