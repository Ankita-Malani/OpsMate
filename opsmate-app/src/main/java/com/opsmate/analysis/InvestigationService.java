package com.opsmate.analysis;

import com.opsmate.anomalydetection.MajorAnomalyDetected;
import com.opsmate.common.ErrorSample;
import com.opsmate.common.SecretRedactor;
import com.opsmate.knowledge.KnowledgeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Builds the prompt (current evidence + retrieved context), asks the insight generator, stores and publishes the result. */
@Slf4j
@Service
@RequiredArgsConstructor
class InvestigationService {

    private final InsightGenerator generator;
    private final KnowledgeService knowledge;
    private final SecretRedactor redactor;
    private final InvestigationRepository repository;
    private final ApplicationEventPublisher events;

    @ApplicationModuleListener
    void investigateMajorAnomaly(MajorAnomalyDetected e) {
        String evidence = e.stats().stream()
                .flatMap(s -> Stream.concat(
                        Stream.of("[%s] errors in window: %d".formatted(s.source(), s.errorCount())),
                        s.samples().stream().map(x -> "  %s %s".formatted(x.time(), x.message()))))
                .collect(Collectors.joining("\n"));

        String query = e.stats().stream().flatMap(s -> s.samples().stream())
                .limit(5).map(ErrorSample::message).collect(Collectors.joining("\n"));
        if (query.isBlank()) {
            query = "errors and failures in " + e.appName();
        }
        List<String> context = knowledge.search(e.tenantId(), e.appName(), query, 5);

        String prompt = """
                Application: %s (tenant %s)
                Errors in window: %d (threshold %d)

                CURRENT EVIDENCE:
                %s

                SIMILAR PAST CONTEXT:
                %s
                """.formatted(e.appName(), e.tenantId(), e.errorCount(), e.threshold(), evidence,
                context.isEmpty() ? "(none)" : String.join("\n---\n", context));

        InvestigationResult result = generator.generate(redactor.redact(prompt));
        String proposed = result.proposedAction() == null ? "NONE" : result.proposedAction().trim().toUpperCase();

        var inv = new Investigation();
        inv.setTenantId(e.tenantId());
        inv.setAppName(e.appName());
        inv.setTriggerEventId(e.eventId());
        inv.setAnomalyEventId(e.anomalyEventId());
        inv.setErrorCount(e.errorCount());
        inv.setConfidence(result.confidence());
        inv.setRootCause(result.rootCause());
        inv.setRecommendedActions(String.join("\n", nullSafe(result.recommendedActions())));
        inv.setWhereToLookNext(String.join("\n", nullSafe(result.whereToLookNext())));
        inv.setEvidence(redactor.redact(evidence));
        inv.setProposedAction(proposed);
        inv.setModel(generator.modelName());
        repository.save(inv);
        log.info("Investigation {} stored for {} (confidence {}, proposed action {})",
                inv.getId(), e.appName(), result.confidence(), proposed);

        knowledge.ingest(e.tenantId(), e.appName(), "incident", inv.getId().toString(),
                "Past incident. Root cause: %s. Actions: %s".formatted(result.rootCause(), inv.getRecommendedActions()));

        events.publishEvent(new InvestigationCompleted(inv.getId(), e.tenantId(), e.appName(), e.errorCount(),
                new InvestigationResult(result.rootCause(), result.confidence(), result.recommendedActions(),
                        result.whereToLookNext(), proposed)));
    }

    private static List<String> nullSafe(List<String> l) {
        return l == null ? List.of() : l;
    }
}
