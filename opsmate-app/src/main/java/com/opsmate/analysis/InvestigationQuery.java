package com.opsmate.analysis;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Public read API of this module (used by the incident API). */
@Service
@RequiredArgsConstructor
public class InvestigationQuery {

    private final InvestigationRepository repository;

    @Transactional(readOnly = true)
    public List<InvestigationResponse> recent(String appName, int limit) {
        var page = PageRequest.of(0, Math.max(1, Math.min(limit, 200)));
        var rows = (appName == null || appName.isBlank())
                ? repository.findAllByOrderByCreatedAtDesc(page)
                : repository.findByAppNameOrderByCreatedAtDesc(appName, page);
        return rows.stream().map(InvestigationQuery::view).toList();
    }

    @Transactional(readOnly = true)
    public Optional<InvestigationResponse> get(UUID id) {
        return repository.findById(id).map(InvestigationQuery::view);
    }

    private static InvestigationResponse view(Investigation i) {
        return new InvestigationResponse(i.getId(), i.getTenantId(), i.getAppName(), i.getErrorCount(),
                i.getConfidence(), i.getRootCause(), lines(i.getRecommendedActions()), lines(i.getWhereToLookNext()),
                i.getProposedAction(), i.getEvidence(), i.getAnomalyEventId(), i.getModel(), i.getCreatedAt());
    }

    private static List<String> lines(String text) {
        return text == null || text.isBlank() ? List.of() : Arrays.asList(text.split("\n"));
    }
}
