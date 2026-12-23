package com.opsmate.remediation;

import java.time.Instant;
import java.util.UUID;

/** Read model of a remediation for the API; the JPA entity never leaves the module. */
public record RemediationResponse(UUID id, UUID investigationId, String tenantId, String appName,
                              RemediationAction action, RemediationStatus status, String description,
                              Instant proposedAt, String decidedBy, Instant decidedAt, Instant executedAt,
                              String result) {

    static RemediationResponse of(Remediation r) {
        return new RemediationResponse(r.getId(), r.getInvestigationId(), r.getTenantId(), r.getAppName(), r.getAction(),
                r.getStatus(), r.getDescription(), r.getProposedAt(), r.getDecidedBy(), r.getDecidedAt(),
                r.getExecutedAt(), r.getResult());
    }
}
