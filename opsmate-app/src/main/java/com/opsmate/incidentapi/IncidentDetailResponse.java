package com.opsmate.incidentapi;

import com.opsmate.analysis.InvestigationResponse;
import com.opsmate.anomalydetection.AnomalyResponse;
import com.opsmate.remediation.RemediationResponse;

import java.util.List;

/** Everything the UI shows on an incident page. */
public record IncidentDetailResponse(InvestigationResponse investigation, AnomalyResponse anomaly, List<RemediationResponse> remediations) {
}
