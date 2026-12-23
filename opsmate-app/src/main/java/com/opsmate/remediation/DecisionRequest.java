package com.opsmate.remediation;

import jakarta.validation.constraints.NotNull;

/** Body of {@code PUT /remediations/{remediation-id}/decision}: the human's verdict on a proposed remediation. */
record DecisionRequest(@NotNull Decision decision) {

    enum Decision {
        APPROVED,
        REJECTED
    }
}
