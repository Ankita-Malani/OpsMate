package com.opsmate.tenantregistry;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Table 1: configuration captured at application onboarding. Other modules only read it. */
@Entity
@Table(name = "app_registration")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AppRegistration {

    @Id
    private UUID id;
    private String tenantId;
    /** Must equal the spring.application.name the app registers with in SBA. Globally unique. */
    @Column(unique = true)
    private String appName;
    private int errorThreshold;
    private int windowMinutes;
    private int cooldownMinutes;
    /** Comma separated connector names, e.g. "SBA,SPLUNK". */
    private String sources;
    private String splunkIndex;
    /** Optional Cloud Foundry app GUID; when empty the connector looks the app up by name. */
    private String cfAppGuid;
    @Builder.Default
    private boolean active = true;
    @Builder.Default
    private Instant createdAt = Instant.now();
    @Builder.Default
    private Instant updatedAt = Instant.now();
    private String createdBy;
    private String updatedBy;
    /** Optimistic lock: concurrent edits fail with 409 instead of silently overwriting each other. */
    @Version
    private Long version;

    public Set<String> sourceSet() {
        if (sources == null) {
            return Set.of();
        }
        return Arrays.stream(sources.split(","))
                .map(String::trim).map(String::toUpperCase)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }
}
