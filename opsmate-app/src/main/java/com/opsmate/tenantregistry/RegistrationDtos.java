package com.opsmate.tenantregistry;

import static com.opsmate.common.OpsmateConstant.UUID_REGEX;


import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request/response shapes of the registry API. The JPA entity is never exposed. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class RegistrationDtos {


    /** POST /registrations. Omitted numbers take the platform defaults (10 errors / 15 min window / 30 min cooldown). */
    public record RegistrationRequest(
            @NotBlank @Pattern(regexp = "^[a-z0-9][a-z0-9-]{1,62}$", message = "lower-case letters, digits and '-', 2-63 chars") String tenantId,
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9._-]{0,199}$", message = "must equal the app's spring.application.name") String appName,
            @Min(1) @Max(100000) Integer errorThreshold,
            @Min(1) @Max(1440) Integer windowMinutes,
            @Min(0) @Max(10080) Integer cooldownMinutes,
            @Size(max = 4) List<@NotBlank String> sources,
            @Pattern(regexp = "^[A-Za-z0-9_.-]{1,100}$") String splunkIndex,
            @Pattern(regexp = UUID_REGEX, message = "must be a UUID") String cfAppGuid) {
    }

    /**
     * PATCH /registrations/{registration-id}. Only non-null fields change; tenantId and appName are immutable.
     * {@code active=false} stops monitoring (soft delete), {@code active=true} resumes it.
     */
    public record UpdateRequest(
            @NotNull(message = "version is required (optimistic locking)") Long version,
            Boolean active,
            @Min(1) @Max(100000) Integer errorThreshold,
            @Min(1) @Max(1440) Integer windowMinutes,
            @Min(0) @Max(10080) Integer cooldownMinutes,
            @Size(min = 1, max = 4) List<@NotBlank String> sources,
            @Pattern(regexp = "^[A-Za-z0-9_.-]{1,100}$") String splunkIndex,
            @Pattern(regexp = UUID_REGEX, message = "must be a UUID") String cfAppGuid) {
    }

    public record RegistrationResponse(
            UUID id, String tenantId, String appName, int errorThreshold, int windowMinutes, int cooldownMinutes,
            List<String> sources, String splunkIndex, String cfAppGuid, boolean active, long version,
            Instant createdAt, Instant updatedAt, String createdBy, String updatedBy) {

        static RegistrationResponse of(AppRegistration r) {
            return new RegistrationResponse(r.getId(), r.getTenantId(), r.getAppName(), r.getErrorThreshold(),
                    r.getWindowMinutes(), r.getCooldownMinutes(),
                    r.sourceSet().stream().sorted().toList(), r.getSplunkIndex(), r.getCfAppGuid(), r.isActive(),
                    r.getVersion() == null ? 0 : r.getVersion(), r.getCreatedAt(), r.getUpdatedAt(),
                    r.getCreatedBy(), r.getUpdatedBy());
        }
    }

    public record AuditEntryResponse(UUID id, String action, String actor, String details, Instant occurredAt) {

        static AuditEntryResponse of(RegistrationAudit a) {
            return new AuditEntryResponse(a.getId(), a.getAction(), a.getActor(), a.getDetails(), a.getOccurredAt());
        }
    }

    /** Cursor page (Zalando rules #160, #248): {@code nextCursor} is null on the last page; no total count (#254). */
    public record PageResult<T>(List<T> items, String nextCursor) {
    }
}
