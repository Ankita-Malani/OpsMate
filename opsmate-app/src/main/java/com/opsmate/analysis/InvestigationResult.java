package com.opsmate.analysis;

import java.util.List;

/**
 * Structured answer we ask the LLM for (Spring AI maps the JSON onto this record).
 * proposedAction is one of NONE | RESTART_APP; it is only ever a proposal that a human must approve.
 */
public record InvestigationResult(String rootCause,
                                  String confidence,              // HIGH | MEDIUM | LOW
                                  List<String> recommendedActions,
                                  List<String> whereToLookNext,
                                  String proposedAction) {
}
