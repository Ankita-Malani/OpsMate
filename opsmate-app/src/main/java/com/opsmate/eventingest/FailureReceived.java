package com.opsmate.eventingest;

/**
 * Internal (Spring) event published after a Kafka failure message was validated and stored.
 * status: DOWN/OFFLINE/OUT_OF_SERVICE (env or deployment failure) or EXCEPTIONS (function failure).
 */
public record FailureReceived(String eventId, String appName, String status) {

    public boolean healthFailure() {
        return "DOWN".equals(status) || "OFFLINE".equals(status) || "OUT_OF_SERVICE".equals(status);
    }
}
