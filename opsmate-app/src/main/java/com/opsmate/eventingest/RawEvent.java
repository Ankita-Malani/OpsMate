package com.opsmate.eventingest;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/** Table 2: raw failure events, kept for a few days (see RawEventRetention). */
@Entity
@Table(name = "raw_event")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
class RawEvent {
    @Id
    @Builder.Default
    private UUID id = UUID.randomUUID();
    private String eventId;
    private String appName;
    private long errorDelta;
    @JdbcTypeCode(SqlTypes.JSON)
    private String payload;
    @Builder.Default
    private Instant receivedAt = Instant.now();
}
