package com.opsmate.remediation;

import com.opsmate.analysis.InvestigationCompleted;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;

/**
 * Owns the remediation lifecycle. Proposals are created from investigations; nothing executes until a
 * human approves it (PUT /remediations/{remediation-id}/decision).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RemediationService {

    private final RemediationRepository repository;
    private final RemediationExecutor executor;

    @ApplicationModuleListener
    void proposeRemediation(InvestigationCompleted e) {
        Optional<RemediationAction> action = parse(e.result().proposedAction());
        if (action.isEmpty()) {
            return;
        }
        var r = Remediation.builder()
                .investigationId(e.investigationId())
                .tenantId(e.tenantId())
                .appName(e.appName())
                .action(action.get())
                .description("%s proposed by AI analysis for %s. Root cause: %s. Requires human approval."
                        .formatted(action.get(), e.appName(), e.result().rootCause()))
                .build();
        repository.save(r);
        log.info("Remediation {} PROPOSED: {} for {}", r.getId(), r.getAction(), r.getAppName());
    }

    public RemediationResponse approve(UUID id, String user) {
        Remediation r = load(id);
        r.approve(user);
        repository.save(r);

        r.startExecution();
        repository.save(r);
        try {
            r.finishExecution(true, executor.execute(r));
        } catch (Exception ex) {
            log.error("Remediation {} failed", id, ex);
            r.finishExecution(false, "FAILED: " + ex.getMessage());
        }
        return RemediationResponse.of(repository.save(r));
    }

    public RemediationResponse reject(UUID id, String user) {
        Remediation r = load(id);
        r.reject(user);
        return RemediationResponse.of(repository.save(r));
    }

    public RemediationResponse get(UUID id) {
        return RemediationResponse.of(load(id));
    }

    public List<RemediationResponse> list(RemediationStatus status) {
        var rows = status == null ? repository.findAllByOrderByProposedAtDesc()
                : repository.findByStatusOrderByProposedAtDesc(status);
        return rows.stream().map(RemediationResponse::of).toList();
    }

    public List<RemediationResponse> forInvestigation(UUID investigationId) {
        return repository.findByInvestigationIdOrderByProposedAtDesc(investigationId).stream()
                .map(RemediationResponse::of).toList();
    }

    private Remediation load(UUID id) {
        return repository.findById(id).orElseThrow(() -> new NoSuchElementException("Remediation not found: " + id));
    }

    private static Optional<RemediationAction> parse(String value) {
        if (value == null || value.isBlank() || value.equalsIgnoreCase("NONE")) {
            return Optional.empty();
        }
        try {
            return Optional.of(RemediationAction.valueOf(value.trim().toUpperCase()));
        } catch (IllegalArgumentException ex) {
            log.warn("Ignoring proposed action outside the catalogue: {}", value);
            return Optional.empty();
        }
    }
}
