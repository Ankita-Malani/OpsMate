# OpsMate

Event-driven failure analysis for your applications (proof of concept).

```
monitored apps -> Spring Boot Admin (SBA) -> Kafka -> OpsMate (Spring Boot + Spring Modulith)
                                                       |  count errors vs per-app threshold
                                                       |  only above threshold: Postgres + pgvector context + LLM root cause
                                                       v
                                         human-approved remediation  <->  REST (Swagger UI) <-> front end
```

Stack: Java 25, Spring Boot 4.2.1, Spring Modulith 2.2.0, Spring Boot Admin 4.2.0, Spring AI 2.1.1 (Gemini via the
OpenAI-compatible client), Postgres + pgvector, Kafka, Flyway, Lombok.

| Project | What it is |
|---|---|
| `opsmate-sba-server` | Spring Boot Admin server. Watches registered apps, publishes failure events to Kafka. |
| `opsmate-app` | The OpsMate modular monolith. Modulith modules: `tenantregistry`, `eventingest`, `appdatasource` (SBA / Splunk / Cloud Foundry connectors), `anomalydetection`, `knowledge`, `analysis`, `remediation`, `incidentapi`, `notification`, `common`. |
| `../opsmate-sample-services` | **Separate project**, not part of OpsMate: three demo tenant apps with a `/chaos/failures` resource to simulate failures. |

Failure kinds: *function* (exceptions, health UP), *environment* and *deployment* (health DOWN).

## Prerequisites

JDK 25, Maven 3.9+, Docker Desktop. Check: `java -version`, `mvn -v`, `docker --version`.

## Build and test

```powershell
mvn clean install -DskipITs   # compile + unit tests (53 tests) + package
mvn clean install            # also runs the Spring Modulith integration tests (*IT); needs Docker (Testcontainers)
```

## Run with Docker (recommended)

1. Start the platform (Postgres, Kafka, SBA, OpsMate; mock AI, dry-run remediation, dev-only logins):

```powershell
docker compose -f docker-compose.full.yml up -d --build
```

2. Start the demo tenant apps from the sibling project:

```powershell
cd ..\opsmate-sample-services
docker compose up -d --build
cd ..\opsmate
```

3. Run the demo (registers 3 tenants, breaks them, waits for incidents, approves one remediation):

```powershell
./scripts/demo.ps1
```

| URL | Login |
|---|---|
| SBA UI http://localhost:9090 | `admin` / `admin-local` |
| Swagger http://localhost:8080/swagger-ui.html | `viewer` / `viewer-local`; approve: `approver` / `approver-local`; register apps: `admin` / `admin-local` |

Break and heal an app by hand:

```powershell
./scripts/chaos.ps1 -Service payments -Mode function -Count 6
./scripts/chaos.ps1 -Service orders -Mode env
./scripts/chaos.ps1 -Service payments -Mode recover
```

## Run from the terminal (no app containers)

```powershell
docker compose up -d                         # only Postgres + Kafka
mvn -q install -DskipTests
mvn -pl opsmate-sba-server spring-boot:run
mvn -pl opsmate-app spring-boot:run "-Dspring-boot.run.profiles=local"
# in ..\opsmate-sample-services:
$env:SERVICE_NAME = "payments-service"; $env:SERVICE_PORT = "8081"; mvn spring-boot:run
```

Then `./scripts/register-tenants.ps1` and `./scripts/chaos.ps1 ...`.

## Real LLM: Google Gemini (free tier)

```powershell
$env:GEMINI_API_KEY = "<key from https://aistudio.google.com/apikey>"
$env:OPSMATE_PROFILES = "gemini"
docker compose -f docker-compose.full.yml up -d --build
```

Chat `gemini-2.5-flash`, embeddings `gemini-embedding-001` (1536 dimensions, must match the pgvector column). Free-tier
prompts may be used by Google; only redacted log excerpts are sent. Without a key keep the default `local` profile.

## REST API (Zalando style: plural kebab-case resources, no verbs)

| Resource | Notes |
|---|---|
| `POST/GET /registrations`, `GET/PUT/DELETE /registrations/{registration-id}`, `GET /registrations/{registration-id}/audit-entries` | onboard apps, thresholds, sources; cursor pagination |
| `GET /anomalies`, `GET /incidents`, `GET /incidents/{incident-id}` | what was detected and the AI analysis |
| `GET /remediations`, `PUT /remediations/{remediation-id}/decision` | human approves or rejects a suggested fix |

Roles: VIEWER (read), APPROVER (decide), ADMIN, TENANT_ADMIN (own tenant). Production uses JWT
(`opsmate.security.mode=jwt`, `OIDC_ISSUER_URI`, `tenant_id` claim); the `local` profile uses basic auth.

## Conventions

Modules: controller -> service -> repository -> JPA entity; entities never leave their module (`*Response` DTOs),
Modulith events between modules, constants in `OpsmateConstant`, builders for entity creation, Lombok throughout.

## What was verified

- Compiles and all unit tests pass on JDK 25 + Boot 4.2.1; `ModularityTest` verifies the Modulith module boundaries.
- The `*IT` tests compile but were **not executed** here (no Docker in the build environment). Run `mvn clean install` on a machine with Docker.
- The Docker images and compose files, the Gemini endpoint and the end-to-end demo were **not run**.