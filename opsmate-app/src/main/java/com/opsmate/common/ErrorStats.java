package com.opsmate.common;

import java.util.List;

/** Error count for one source in one window, plus a few sample lines for the LLM. */
public record ErrorStats(String source, long errorCount, List<ErrorSample> samples) {

    public static ErrorStats empty(String source) {
        return new ErrorStats(source, 0, List.of());
    }
}
