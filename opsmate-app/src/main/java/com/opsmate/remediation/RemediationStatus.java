package com.opsmate.remediation;

/** PROPOSED -> APPROVED | REJECTED; APPROVED -> EXECUTING -> SUCCEEDED | FAILED. */
public enum RemediationStatus {
    PROPOSED, APPROVED, REJECTED, EXECUTING, SUCCEEDED, FAILED
}
