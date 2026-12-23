package com.opsmate.support;

import com.opsmate.common.Actor;
import com.opsmate.tenantregistry.RegistrationDtos.RegistrationRequest;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;

/** Builders and helpers shared by the integration tests. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TestData {

    public static final Actor ADMIN = new Actor("it-admin", true, null);

    /** Unique, valid application name (the database is shared between tests). */
    public static String uniqueApp(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    /** Unique, valid tenant id. */
    public static String uniqueTenant() {
        return "t-" + UUID.randomUUID().toString().substring(0, 8);
    }

    public static RegistrationRequest registration(String tenantId, String appName, int threshold, List<String> sources) {
        return new RegistrationRequest(tenantId, appName, threshold, 15, 30, sources, null, null);
    }

    public static RequestPostProcessor viewer() {
        return httpBasic("viewer", "viewer-local");
    }

    public static RequestPostProcessor approver() {
        return httpBasic("approver", "approver-local");
    }

    public static RequestPostProcessor admin() {
        return httpBasic("admin", "admin-local");
    }

    public static RequestPostProcessor tenantAdminOfAcme() {
        return httpBasic("acme-admin", "tenant-local");
    }
}
