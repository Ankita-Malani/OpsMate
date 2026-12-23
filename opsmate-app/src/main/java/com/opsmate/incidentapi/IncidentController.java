package com.opsmate.incidentapi;

import com.opsmate.analysis.InvestigationQuery;
import com.opsmate.analysis.InvestigationResponse;
import com.opsmate.anomalydetection.AnomalyQuery;
import com.opsmate.anomalydetection.AnomalyResponse;
import com.opsmate.remediation.RemediationService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

/**
 * Read API for the front end: detected anomalies (major or not) and incidents (investigations) with
 * summary, root cause and suggested approach. Remediation approval lives under /remediations.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Incidents", description = "Detected anomalies and AI-analysed incidents (read-only)")
class IncidentController {

    private final InvestigationQuery investigations;
    private final AnomalyQuery anomalies;
    private final RemediationService remediations;

    @GetMapping("/incidents")
    List<InvestigationResponse> incidents(@RequestParam(name = "app_name", required = false) String appName,
                                      @RequestParam(defaultValue = "50") int limit) {
        return investigations.recent(appName, limit);
    }

    @GetMapping("/incidents/{incident-id}")
    IncidentDetailResponse incident(@PathVariable("incident-id") UUID id) {
        InvestigationResponse inv = investigations.get(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found"));
        AnomalyResponse anomaly = anomalies.get(inv.anomalyEventId()).orElse(null);
        return new IncidentDetailResponse(inv, anomaly, remediations.forInvestigation(id));
    }

    @GetMapping("/anomalies")
    List<AnomalyResponse> anomalies(@RequestParam(name = "app_name", required = false) String appName,
                                @RequestParam(defaultValue = "50") int limit) {
        return anomalies.recent(appName, limit);
    }
}
