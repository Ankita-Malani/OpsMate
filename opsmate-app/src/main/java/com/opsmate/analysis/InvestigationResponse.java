package com.opsmate.analysis;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Read model for the UI. */
public record InvestigationResponse(UUID id, String tenantId, String appName, long errorCount, String confidence,
                                String rootCause, List<String> recommendedActions, List<String> whereToLookNext,
                                String proposedAction, String evidence, UUID anomalyEventId, String model,
                                Instant createdAt) {
}
