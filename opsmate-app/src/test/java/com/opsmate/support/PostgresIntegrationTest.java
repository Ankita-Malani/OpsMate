package com.opsmate.support;

import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

/**
 * Base class of every integration test. One PostgreSQL 16 + pgvector container is started once per JVM and shared
 * by all test classes (the schema comes from Flyway, so the tests run against the real migrations).
 * Tests share the database, so each test uses unique names (see {@link TestData}) instead of cleaning up.
 *
 * Profiles: "local" (mock LLM, hashed embeddings, basic auth with the dev users) + "it" (no Kafka listener).
 */
@ActiveProfiles({"local", "it"})
public abstract class PostgresIntegrationTest {

    private static final GenericContainer<?> POSTGRES = new GenericContainer<>("pgvector/pgvector:pg16")
            .withEnv("POSTGRES_DB", "opsmate")
            .withEnv("POSTGRES_USER", "opsmate")
            .withEnv("POSTGRES_PASSWORD", "opsmate")
            .withExposedPorts(5432)
            .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\n", 2));

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:postgresql://%s:%d/opsmate"
                .formatted(POSTGRES.getHost(), POSTGRES.getMappedPort(5432)));
        registry.add("spring.datasource.username", () -> "opsmate");
        registry.add("spring.datasource.password", () -> "opsmate");
    }
}
