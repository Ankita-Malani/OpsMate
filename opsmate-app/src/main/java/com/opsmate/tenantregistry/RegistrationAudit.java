package com.opsmate.tenantregistry;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/** Append-only record of a change to a registration (the table rejects UPDATE/DELETE). */
@Entity
@Table(name = "registration_audit")
@Getter
@Setter
@NoArgsConstructor
class RegistrationAudit {
    @Id
    private UUID id = UUID.randomUUID();
    private UUID registrationId;
    private String tenantId;
    private String appName;
    private String action;
    private String actor;
    @JdbcTypeCode(SqlTypes.JSON)
    private String details;
    private Instant occurredAt = Instant.now();
}
