package com.opsmate.common;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

/** Strips tokens, passwords, emails and long digit runs before text is embedded or sent to the LLM. */
@Component
public class SecretRedactor {

    private static final List<Pattern> SECRET_PATTERNS = List.of(
            Pattern.compile("(?i)bearer\\s+[A-Za-z0-9._\\-]+"),
            Pattern.compile("(?i)(password|passwd|secret|token|api[_-]?key)\\s*[=:]\\s*\\S+"),
            Pattern.compile("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}"),
            Pattern.compile("\\b\\d{13,19}\\b"));

    public String redact(String text) {
        String out = text == null ? "" : text;
        for (Pattern p : SECRET_PATTERNS) {
            out = p.matcher(out).replaceAll("[REDACTED]");
        }
        return out;
    }
}
