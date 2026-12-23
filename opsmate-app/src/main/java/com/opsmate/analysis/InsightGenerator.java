package com.opsmate.analysis;

/** Turns a (redacted) prompt into a structured investigation result. A Spring AI chat model (Gemini today) in prod, a mock in the local profile. */
interface InsightGenerator {

    InvestigationResult generate(String prompt);

    String modelName();
}
