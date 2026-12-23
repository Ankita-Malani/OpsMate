package com.opsmate.remediation;

/** Fixed catalogue of actions OpsMate is allowed to run after a human approves. The LLM can only pick from this list. */
public enum RemediationAction {
    RESTART_APP
}
