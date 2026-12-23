package com.opsmate.common;

import java.util.Set;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Shared constants and tunable defaults. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class OpsmateConstant {

    // tenant registry defaults
    public static final int DEFAULT_THRESHOLD = 10;
    public static final int DEFAULT_WINDOW_MINUTES = 15;
    public static final int DEFAULT_COOLDOWN_MINUTES = 30;
    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;
    public static final Set<String> ALLOWED_SOURCES = Set.of("SBA", "SPLUNK", "CLOUDFOUNDRY", "DEMO");
    public static final String SOURCE_SPLUNK = "SPLUNK";
    public static final String UUID_REGEX =
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$";

    // event ingestion
    public static final int INGEST_MAX_SAMPLES = 20;
    public static final int INGEST_MAX_SAMPLE_CHARS = 500;

    // connectors
    public static final int LLM_SAMPLE_LIMIT = 15;
    public static final int SPLUNK_MAX_SAMPLES = 200;
    public static final int CLOUDFOUNDRY_MAX_LINES = 1000;
    public static final Pattern ERROR_LINE_PATTERN = Pattern.compile("\\b(ERROR|FATAL)\\b|Exception");

    // api
    public static final String[] API_PATHS = {"/registrations/**", "/remediations/**", "/incidents/**", "/anomalies/**"};

    // embeddings
    public static final int EMBEDDING_DIMENSIONS = 1536;
}