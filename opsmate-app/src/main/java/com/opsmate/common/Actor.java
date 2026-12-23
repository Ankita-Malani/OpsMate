package com.opsmate.common;

/**
 * The authenticated caller as seen by the services.
 *
 * @param name          username / subject, recorded in audit trails
 * @param platformAdmin true for ROLE_ADMIN: may act on every tenant
 * @param tenantId      the tenant the caller belongs to (token claim "tenant_id"); null if none
 */
public record Actor(String name, boolean platformAdmin, String tenantId) {

    public boolean canAccess(String tenant) {
        return platformAdmin || (tenantId != null && tenantId.equals(tenant));
    }
}
