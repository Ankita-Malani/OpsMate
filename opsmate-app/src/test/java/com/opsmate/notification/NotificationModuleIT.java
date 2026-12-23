package com.opsmate.notification;

import com.opsmate.analysis.InvestigationCompleted;
import com.opsmate.analysis.InvestigationResult;
import com.opsmate.support.PostgresIntegrationTest;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.ApplicationModuleTest.BootstrapMode;
import org.springframework.modulith.test.Scenario;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static com.opsmate.support.TestData.uniqueApp;
import static com.opsmate.support.TestData.uniqueTenant;
import static org.assertj.core.api.Assertions.assertThat;

/** A local JDK HTTP server plays the Teams/Slack incoming webhook. */
@ApplicationModuleTest(mode = BootstrapMode.STANDALONE, extraIncludes = "common")
class NotificationModuleIT extends PostgresIntegrationTest {

    private static final List<String> RECEIVED = new CopyOnWriteArrayList<>();
    private static final HttpServer WEBHOOK = startWebhook();

    private static HttpServer startWebhook() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/hook", exchange -> {
                RECEIVED.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException("cannot start the fake webhook", e);
        }
    }

    @DynamicPropertySource
    static void webhook(DynamicPropertyRegistry registry) {
        registry.add("opsmate.notify.webhook-url", () -> "http://127.0.0.1:" + WEBHOOK.getAddress().getPort() + "/hook");
    }

    @AfterAll
    static void stopWebhook() {
        WEBHOOK.stop(0);
    }

    @Test
    void completedInvestigationIsPostedToTheWebhook(Scenario scenario) {
        String app = uniqueApp("notify");
        var event = new InvestigationCompleted(UUID.randomUUID(), uniqueTenant(), app, 12,
                new InvestigationResult("pool exhausted", "HIGH", List.of("restart the app"), List.of("hikari metrics"), "NONE"));

        scenario.publish(event)
                .andWaitForStateChange(() -> RECEIVED.stream().filter(body -> body.contains(app)).toList(), list -> !list.isEmpty())
                .andVerify(list -> assertThat(list.get(0))
                        .contains("pool exhausted").contains("restart the app").contains("hikari metrics").contains("HIGH"));
    }
}
