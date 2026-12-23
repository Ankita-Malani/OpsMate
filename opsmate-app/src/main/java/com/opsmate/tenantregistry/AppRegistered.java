package com.opsmate.tenantregistry;

import java.util.UUID;

/** Published when an application is onboarded. The knowledge module uses it to bootstrap its chunks. */
public record AppRegistered(UUID id, String tenantId, String appName, String sources) {
}
