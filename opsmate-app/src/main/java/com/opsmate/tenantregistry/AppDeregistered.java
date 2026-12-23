package com.opsmate.tenantregistry;

import java.util.UUID;

/** Published when an application is deactivated. Consumers (e.g. knowledge) can stop or purge per-app data. */
public record AppDeregistered(UUID id, String tenantId, String appName) {
}
