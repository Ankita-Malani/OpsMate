package com.opsmate.remediation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** A proposed remediation and its approval/execution state. */
@Entity
@Table(name = "remediation")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Remediation {
    @Id
    @Builder.Default
    private UUID id = UUID.randomUUID();
    private UUID investigationId;
    private String tenantId;
    private String appName;
    @Enumerated(EnumType.STRING)
    private RemediationAction action;
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private RemediationStatus status = RemediationStatus.PROPOSED;
    @Column(columnDefinition = "text")
    private String description;
    @Builder.Default
    private Instant proposedAt = Instant.now();
    private String decidedBy;
    private Instant decidedAt;
    private Instant executedAt;
    @Column(columnDefinition = "text")
    private String result;

    // ---- domain behaviour: the lifecycle PROPOSED -> APPROVED -> EXECUTING -> SUCCEEDED|FAILED, or PROPOSED -> REJECTED

    public void approve(String user) {
        decide(RemediationStatus.APPROVED, user);
    }

    public void reject(String user) {
        decide(RemediationStatus.REJECTED, user);
    }

    public void startExecution() {
        status = RemediationStatus.EXECUTING;
    }

    public void finishExecution(boolean succeeded, String outcome) {
        status = succeeded ? RemediationStatus.SUCCEEDED : RemediationStatus.FAILED;
        result = outcome;
        executedAt = Instant.now();
    }

    private void decide(RemediationStatus verdict, String user) {
        if (status != RemediationStatus.PROPOSED) {
            throw new IllegalStateException("Remediation is " + status + ", only PROPOSED can be decided");
        }
        status = verdict;
        decidedBy = user;
        decidedAt = Instant.now();
    }
}
