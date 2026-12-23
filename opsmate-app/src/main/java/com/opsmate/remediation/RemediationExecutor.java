package com.opsmate.remediation;

import tools.jackson.databind.JsonNode;
import com.opsmate.tenantregistry.AppRegistration;
import com.opsmate.tenantregistry.RegistrationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Runs an approved action. SAFE BY DEFAULT: opsmate.remediation.dry-run=true only logs what would happen.
 * Set it to false AND configure opsmate.cf.api-url + token to really restart a Cloud Foundry app
 * (POST /v3/apps/{guid}/actions/restart).
 */
@Slf4j
@Component
class RemediationExecutor {

    private final RegistrationService registrations;
    private final RestClient cf;
    private final boolean dryRun;

    RemediationExecutor(RegistrationService registrations, RestClient.Builder builder,
                        @Value("${opsmate.remediation.dry-run:true}") boolean dryRun,
                        @Value("${opsmate.cf.api-url:}") String cfApiUrl,
                        @Value("${opsmate.cf.token:}") String cfToken) {
        this.registrations = registrations;
        this.dryRun = dryRun;
        this.cf = cfApiUrl.isBlank() ? null
                : builder.clone().baseUrl(cfApiUrl).defaultHeader("Authorization", "Bearer " + cfToken).build();
    }

    /** Returns a human-readable result; throws on failure so the caller can mark the remediation FAILED. */
    String execute(Remediation remediation) {
        return switch (remediation.getAction()) {
            case RESTART_APP -> restartApp(remediation);
        };
    }

    private String restartApp(Remediation r) {
        if (dryRun || cf == null) {
            String why = dryRun ? "dry-run enabled" : "Cloud Foundry API not configured";
            log.warn("DRY-RUN restart of {} ({})", r.getAppName(), why);
            return "DRY-RUN: would restart " + r.getAppName() + " (" + why + ")";
        }
        String guid = registrations.findActive(r.getAppName()).map(AppRegistration::getCfAppGuid).orElse(null);
        if (guid == null || guid.isBlank()) {
            JsonNode apps = cf.get().uri("/v3/apps?names={n}", r.getAppName()).retrieve().body(JsonNode.class);
            JsonNode first = apps == null ? null : apps.path("resources").path(0);
            guid = first == null || first.isMissingNode() ? null : first.path("guid").asText(null);
        }
        if (guid == null) {
            throw new IllegalStateException("Cloud Foundry app not found: " + r.getAppName());
        }
        cf.post().uri("/v3/apps/{guid}/actions/restart", guid).retrieve().toBodilessEntity();
        return "Restart requested for " + r.getAppName() + " (guid " + guid + ")";
    }
}
