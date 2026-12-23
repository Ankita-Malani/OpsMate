package com.opsmate.analysis;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.util.List;

/** Offline stand-in so the whole pipeline can be demoed without any LLM account. Active only in the "local" profile. */
@Service
@Profile("local")
class MockInsightGenerator implements InsightGenerator {

    @Override
    public InvestigationResult generate(String prompt) {
        boolean timeout = prompt.toLowerCase().contains("timeout");
        return new InvestigationResult(
                timeout
                        ? "LOCAL MOCK: downstream calls are timing out, which points to a stuck connection pool or a slow dependency."
                        : "LOCAL MOCK: elevated error rate; no LLM is configured, so this is a canned answer.",
                "LOW",
                List.of("Check recent deployments and configuration changes for this app",
                        "Inspect the dependency named in the log samples",
                        "If errors persist, approve the proposed restart"),
                List.of("Cloud Foundry app logs", "Splunk index for this app", "Recent commits and pipeline runs"),
                "RESTART_APP");
    }

    @Override
    public String modelName() {
        return "local-mock";
    }
}
