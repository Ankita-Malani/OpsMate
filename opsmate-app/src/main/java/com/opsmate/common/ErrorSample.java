package com.opsmate.common;

import java.time.Instant;

public record ErrorSample(String source, Instant time, String message) {
}
