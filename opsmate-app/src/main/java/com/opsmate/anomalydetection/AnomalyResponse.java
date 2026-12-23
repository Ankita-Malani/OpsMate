package com.opsmate.anomalydetection;

import java.time.Instant;
import java.util.UUID;

/** Read model for the UI. {@code stats} is the per-source breakdown as a JSON string. */
public record AnomalyResponse(UUID id, String eventId, String tenantId, String appName, long errorCount,
                          int threshold, boolean major, String stats, Instant createdAt) {
}
