package com.opsmate.analysis;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/**
 * Real analysis through Spring AI's ChatClient. The model behind it is configuration, not code: today Google Gemini
 * via its OpenAI-compatible endpoint (free tier with an AI Studio key); Azure OpenAI, OpenAI or Mistral work by
 * swapping the Spring AI starter and the spring.ai.* properties. Active in every profile except "local".
 */
@Service
@Profile("!local")
class LlmInsightGenerator implements InsightGenerator {

    private static final String SYSTEM = """
            You are OpsMate, an SRE assistant. You receive error evidence for one application plus
            similar past context. Use ONLY the supplied evidence; do not invent log lines, services or
            versions. If the evidence is insufficient, say so and set confidence to LOW.
            Respond with: rootCause (short, specific), confidence (HIGH|MEDIUM|LOW),
            recommendedActions (ordered, concrete, safe first), whereToLookNext (systems/logs/repos to check),
            proposedAction: exactly one of NONE or RESTART_APP. Use RESTART_APP only when the evidence points to a
            stuck or transient application fault that a restart would plausibly clear; otherwise NONE.
            A human approves every proposed action, but be conservative.
            """;

    private final ChatClient chat;
    private final String model;

    LlmInsightGenerator(ChatClient.Builder chatBuilder,
                        @Value("${spring.ai.openai.chat.options.model}") String model) {
        this.chat = chatBuilder.defaultSystem(SYSTEM).build();
        this.model = model;
    }

    @Override
    public InvestigationResult generate(String prompt) {
        // Passed as a template *parameter*: logs contain '{' '}' which would break template parsing.
        return chat.prompt()
                .user(u -> u.text("{input}").param("input", prompt))
                .call()
                .entity(InvestigationResult.class);
    }

    @Override
    public String modelName() {
        return model;
    }
}
