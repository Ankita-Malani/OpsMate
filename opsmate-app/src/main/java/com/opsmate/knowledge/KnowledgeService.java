package com.opsmate.knowledge;

import com.opsmate.common.SecretRedactor;
import com.opsmate.tenantregistry.AppRegistered;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * RAG layer on top of pgvector (Spring AI VectorStore). Every chunk carries tenantId + appName
 * metadata and every search filters on both, so one tenant/app never sees another's data.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeService {

    private final VectorStore store;
    private final SecretRedactor redactor;
    private final TokenTextSplitter splitter = new TokenTextSplitter();

    /** Chunk + redact + embed + store. sourceType e.g. registration | runbook | incident | logs. */
    public void ingest(String tenantId, String appName, String sourceType, String sourceRef, String text) {
        var doc = new Document(redactor.redact(text), Map.of(
                "tenantId", tenantId,
                "appName", appName,
                "sourceType", sourceType,
                "sourceRef", sourceRef,
                "ingestedAt", Instant.now().toString()));
        List<Document> chunks = splitter.apply(List.of(doc));
        store.add(chunks);
        log.info("Stored {} chunk(s) for {}/{} [{}]", chunks.size(), tenantId, appName, sourceType);
    }

    /** Top-k similar chunks (past incidents, runbooks...) for this tenant+app. */
    public List<String> search(String tenantId, String appName, String query, int topK) {
        var b = new FilterExpressionBuilder();
        var filter = b.and(b.eq("tenantId", tenantId), b.eq("appName", appName)).build();
        return store.similaritySearch(SearchRequest.builder()
                        .query(query).topK(topK).filterExpression(filter).build())
                .stream().map(Document::getText).toList();
    }

    /** Bootstrap knowledge when an app is onboarded. Extend: pull README/runbooks from Git, history from Splunk. */
    @ApplicationModuleListener
    void indexRegisteredApp(AppRegistered e) {
        ingest(e.tenantId(), e.appName(), "registration", e.id().toString(),
                "Application %s is registered for tenant %s. Monitored via SBA; configured log sources: %s."
                        .formatted(e.appName(), e.tenantId(), e.sources()));
    }
}
