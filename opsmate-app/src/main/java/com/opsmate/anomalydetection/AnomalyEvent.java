package com.opsmate.anomalydetection;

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

/** One evaluation of a failure event against the app's threshold (major or not). */
@Entity
@Table(name = "anomaly_event")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
class AnomalyEvent {
    @Id
    @Builder.Default
    private UUID id = UUID.randomUUID();
    private String eventId;
    private String tenantId;
    private String appName;
    private long errorCount;
    private int threshold;
    private boolean major;
    @JdbcTypeCode(SqlTypes.JSON)
    private String stats;
    @Builder.Default
    private Instant createdAt = Instant.now();
}
