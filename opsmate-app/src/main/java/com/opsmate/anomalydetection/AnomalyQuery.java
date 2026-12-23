package com.opsmate.anomalydetection;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Public read API of this module (used by the incident API). */
@Service
@RequiredArgsConstructor
public class AnomalyQuery {

    private final AnomalyEventRepository repository;

    @Transactional(readOnly = true)
    public List<AnomalyResponse> recent(String appName, int limit) {
        var page = PageRequest.of(0, Math.max(1, Math.min(limit, 200)));
        var rows = (appName == null || appName.isBlank())
                ? repository.findAllByOrderByCreatedAtDesc(page)
                : repository.findByAppNameOrderByCreatedAtDesc(appName, page);
        return rows.stream().map(AnomalyQuery::view).toList();
    }

    @Transactional(readOnly = true)
    public Optional<AnomalyResponse> get(UUID id) {
        return id == null ? Optional.empty() : repository.findById(id).map(AnomalyQuery::view);
    }

    private static AnomalyResponse view(AnomalyEvent e) {
        return new AnomalyResponse(e.getId(), e.getEventId(), e.getTenantId(), e.getAppName(), e.getErrorCount(),
                e.getThreshold(), e.isMajor(), e.getStats(), e.getCreatedAt());
    }
}
