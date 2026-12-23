package com.opsmate.anomalydetection;

import com.opsmate.common.ErrorStats;

import java.util.List;
import java.util.UUID;

public record MajorAnomalyDetected(String eventId, UUID anomalyEventId, String tenantId, String appName,
                                   long errorCount, int threshold, List<ErrorStats> stats) {
}
