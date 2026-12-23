package com.opsmate.analysis;

import java.util.UUID;

public record InvestigationCompleted(UUID investigationId, String tenantId, String appName,
                                     long errorCount, InvestigationResult result) {
}
