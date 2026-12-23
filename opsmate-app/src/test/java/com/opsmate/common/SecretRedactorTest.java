package com.opsmate.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecretRedactorTest {

    private final SecretRedactor redactor = new SecretRedactor();

    @Test
    void redactsEmailsTokensAndLongDigitRuns() {
        String out = redactor.redact("user jane.doe@example.com sent Bearer abc.def-123 card 4111111111111111 password=hunter2");
        assertFalse(out.contains("jane.doe@example.com"));
        assertFalse(out.contains("abc.def-123"));
        assertFalse(out.contains("4111111111111111"));
        assertFalse(out.contains("hunter2"));
        assertTrue(out.contains("[REDACTED]"));
    }

    @Test
    void leavesPlainTextAndHandlesNull() {
        assertEquals("connection timed out after 30000ms", redactor.redact("connection timed out after 30000ms"));
        assertEquals("", redactor.redact(null));
    }
}

