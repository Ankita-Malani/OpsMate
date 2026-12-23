package com.opsmate.notification;

import com.opsmate.analysis.InvestigationCompleted;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/** Sends the result out. Logs always; posts to a Teams/Slack-style incoming webhook if one is configured. */
@Slf4j
@Service
class NotificationService {

    private final RestClient http;
    private final String webhookUrl;

    NotificationService(RestClient.Builder builder, @Value("${opsmate.notify.webhook-url:}") String webhookUrl) {
        this.http = builder.build();
        this.webhookUrl = webhookUrl;
    }

    @ApplicationModuleListener
    void notifyInvestigationCompleted(InvestigationCompleted e) {
        var r = e.result();
        String text = """
                OpsMate: %s (%d errors)
                Root cause (%s confidence): %s
                Recommended actions:
                %s
                Where to look next:
                %s
                """.formatted(e.appName(), e.errorCount(), r.confidence(), r.rootCause(),
                bullets(r.recommendedActions()), bullets(r.whereToLookNext()));
        log.info("\n{}", text);
        if (!webhookUrl.isBlank()) {
            http.post().uri(webhookUrl).body(Map.of("text", text)).retrieve().toBodilessEntity();
        }
    }

    private static String bullets(List<String> items) {
        return items == null ? "-" : items.stream().map(s -> " - " + s).reduce("", (a, b) -> a + b + "\n");
    }
}
