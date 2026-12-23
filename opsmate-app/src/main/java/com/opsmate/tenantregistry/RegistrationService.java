package com.opsmate.tenantregistry;

import static com.opsmate.common.OpsmateConstant.DEFAULT_THRESHOLD;
import static com.opsmate.common.OpsmateConstant.DEFAULT_WINDOW_MINUTES;
import static com.opsmate.common.OpsmateConstant.DEFAULT_COOLDOWN_MINUTES;
import static com.opsmate.common.OpsmateConstant.DEFAULT_PAGE_SIZE;
import static com.opsmate.common.OpsmateConstant.MAX_PAGE_SIZE;
import static com.opsmate.common.OpsmateConstant.ALLOWED_SOURCES;
import static com.opsmate.common.OpsmateConstant.SOURCE_SPLUNK;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import com.opsmate.common.Actor;
import com.opsmate.tenantregistry.RegistrationDtos.AuditEntryResponse;
import com.opsmate.tenantregistry.RegistrationDtos.PageResult;
import com.opsmate.tenantregistry.RegistrationDtos.RegistrationRequest;
import com.opsmate.tenantregistry.RegistrationDtos.RegistrationResponse;
import com.opsmate.tenantregistry.RegistrationDtos.UpdateRequest;
import com.opsmate.tenantregistry.RegistrationExceptions.Conflict;
import com.opsmate.tenantregistry.RegistrationExceptions.Invalid;
import com.opsmate.tenantregistry.RegistrationExceptions.NotFound;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * opsmate-tenant-registry-service: onboarding and configuration of monitored applications.
 *
 * Rules enforced here (not in the controller, so every caller gets them):
 *  - tenant isolation: non-admins act only on their own tenant; a foreign registration looks like "not found";
 *  - appName is globally unique (SBA identifies instances by name only) and can never be taken over by another tenant;
 *  - tenantId and appName are immutable after creation;
 *  - per-tenant quota of active apps; allowed sources only; SPLUNK requires an index;
 *  - optimistic locking on update; every change is written to the append-only audit table in the same transaction;
 *  - other modules are told through events (AppRegistered, AppDeregistered), which Modulith persists transactionally.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RegistrationService {


    private final AppRegistrationRepository repository;
    private final RegistrationAuditRepository auditRepository;
    private final ApplicationEventPublisher events;
    private final ObjectMapper mapper;
    private final MeterRegistry meters;
    @Value("${opsmate.registration.max-apps-per-tenant:200}")
    private final int maxAppsPerTenant;
    @Value("${opsmate.registration.allow-demo-source:false}")
    private final boolean allowDemoSource;

    // ---------------------------------------------------------------- used by other modules (no actor)

    /** Hot path: called for every failure event. Unique-indexed lookup; deliberately not tenant-filtered. */
    @Transactional(readOnly = true)
    public Optional<AppRegistration> findActive(String appName) {
        return repository.findByAppNameAndActiveTrue(appName);
    }

    // ---------------------------------------------------------------- commands

    @Transactional
    public RegistrationResponse register(Actor actor, RegistrationRequest r) {
        requireTenant(actor, r.tenantId());
        List<String> sources = normalizeSources(r.sources());
        requireSplunkIndex(sources, r.splunkIndex());

        if (repository.findByAppName(r.appName()).isPresent()) {
            // same message whether it is ours or someone else's: do not reveal other tenants' apps
            throw new Conflict("An application named '" + r.appName() + "' is already registered");
        }
        requireQuota(r.tenantId());

        var reg = AppRegistration.builder()
                .id(UUID.randomUUID())
                .tenantId(r.tenantId())
                .appName(r.appName())
                .errorThreshold(r.errorThreshold() != null ? r.errorThreshold() : DEFAULT_THRESHOLD)
                .windowMinutes(r.windowMinutes() != null ? r.windowMinutes() : DEFAULT_WINDOW_MINUTES)
                .cooldownMinutes(r.cooldownMinutes() != null ? r.cooldownMinutes() : DEFAULT_COOLDOWN_MINUTES)
                .sources(String.join(",", sources))
                .splunkIndex(r.splunkIndex())
                .cfAppGuid(r.cfAppGuid())
                .active(true)
                .createdBy(actor.name())
                .updatedBy(actor.name())
                .build();
        try {
            repository.saveAndFlush(reg);
        } catch (DataIntegrityViolationException e) {
            throw new Conflict("An application named '" + r.appName() + "' is already registered");
        }
        audit(reg, "CREATED", actor, Map.of("after", snapshot(reg)));
        events.publishEvent(new AppRegistered(reg.getId(), reg.getTenantId(), reg.getAppName(), reg.getSources()));
        count("created");
        log.info("Registered {} for tenant {} by {}", reg.getAppName(), reg.getTenantId(), actor.name());
        return RegistrationResponse.of(reg);
    }

    @Transactional
    public RegistrationResponse update(Actor actor, UUID id, UpdateRequest u) {
        AppRegistration reg = load(actor, id);
        if (!u.version().equals(reg.getVersion())) {
            throw new Conflict("Registration was changed by someone else (current version " + reg.getVersion() + ")");
        }
        Map<String, Object> before = snapshot(reg);

        if (u.errorThreshold() != null) {
            reg.setErrorThreshold(u.errorThreshold());
        }
        if (u.windowMinutes() != null) {
            reg.setWindowMinutes(u.windowMinutes());
        }
        if (u.cooldownMinutes() != null) {
            reg.setCooldownMinutes(u.cooldownMinutes());
        }
        if (u.sources() != null) {
            reg.setSources(String.join(",", normalizeSources(u.sources())));
        }
        if (u.splunkIndex() != null) {
            reg.setSplunkIndex(u.splunkIndex());
        }
        if (u.cfAppGuid() != null) {
            reg.setCfAppGuid(u.cfAppGuid());
        }
        requireSplunkIndex(reg.sourceSet(), reg.getSplunkIndex());

        boolean deactivated = false;
        if (u.active() != null && u.active() != reg.isActive()) {
            if (u.active()) {
                requireQuota(reg.getTenantId());
            }
            deactivated = !u.active();
            reg.setActive(u.active());
        }

        Map<String, Object> after = snapshot(reg);
        if (before.equals(after)) {
            return RegistrationResponse.of(reg); // nothing changed: no write, no audit noise
        }
        reg.setUpdatedAt(Instant.now());
        reg.setUpdatedBy(actor.name());
        repository.saveAndFlush(reg); // optimistic-lock failure surfaces here as 409
        audit(reg, "UPDATED", actor, Map.of("before", before, "after", after));
        if (deactivated) {
            events.publishEvent(new AppDeregistered(reg.getId(), reg.getTenantId(), reg.getAppName()));
        }
        count("updated");
        return RegistrationResponse.of(reg);
    }

    // ---------------------------------------------------------------- queries

    @Transactional(readOnly = true)
    public RegistrationResponse get(Actor actor, UUID id) {
        return RegistrationResponse.of(load(actor, id));
    }

    /** Keyset pagination on appName: the cursor is the last appName of the previous page. */
    @Transactional(readOnly = true)
    public PageResult<RegistrationResponse> list(Actor actor, String tenantFilter, Boolean active, Integer limit, String cursor) {
        String tenant = visibleTenant(actor, tenantFilter);
        String after = decodeCursor(cursor);
        int pageSize = limit == null ? DEFAULT_PAGE_SIZE : Math.min(Math.max(limit, 1), MAX_PAGE_SIZE);

        Specification<AppRegistration> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (tenant != null) {
                p.add(cb.equal(root.get("tenantId"), tenant));
            }
            if (active != null) {
                p.add(cb.equal(root.get("active"), active));
            }
            if (after != null) {
                p.add(cb.greaterThan(root.get("appName"), after));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        // one extra row tells whether another page exists; a first page that is not full needs no count query
        List<AppRegistration> rows = repository.findAll(spec, PageRequest.of(0, pageSize + 1, Sort.by("appName"))).getContent();
        boolean hasMore = rows.size() > pageSize;
        List<AppRegistration> pageRows = hasMore ? rows.subList(0, pageSize) : rows;
        String nextCursor = hasMore ? encodeCursor(pageRows.get(pageRows.size() - 1).getAppName()) : null;
        return new PageResult<>(pageRows.stream().map(RegistrationResponse::of).toList(), nextCursor);
    }

    @Transactional(readOnly = true)
    public List<AuditEntryResponse> auditEntries(Actor actor, UUID id) {
        AppRegistration reg = load(actor, id);
        return auditRepository.findByRegistrationIdOrderByOccurredAtDesc(reg.getId(), PageRequest.of(0, 200))
                .stream().map(AuditEntryResponse::of).toList();
    }

    // ---------------------------------------------------------------- helpers

    /** Not found and "belongs to another tenant" are indistinguishable on purpose. */
    private AppRegistration load(Actor actor, UUID id) {
        return repository.findById(id)
                .filter(r -> actor.canAccess(r.getTenantId()))
                .orElseThrow(() -> new NotFound("Registration not found: " + id));
    }

    private static String visibleTenant(Actor actor, String tenantFilter) {
        if (actor.platformAdmin()) {
            return blankToNull(tenantFilter);
        }
        if (actor.tenantId() == null) {
            throw new AccessDeniedException("No tenant is associated with this account");
        }
        if (tenantFilter != null && !tenantFilter.isBlank() && !tenantFilter.equals(actor.tenantId())) {
            throw new AccessDeniedException("Not allowed to list another tenant");
        }
        return actor.tenantId();
    }

    private static void requireTenant(Actor actor, String tenantId) {
        if (!actor.canAccess(tenantId)) {
            throw new AccessDeniedException("Not allowed to act on tenant '" + tenantId + "'");
        }
    }

    private void requireQuota(String tenantId) {
        if (repository.countByTenantIdAndActiveTrue(tenantId) >= maxAppsPerTenant) {
            throw new Conflict("Tenant '" + tenantId + "' reached its limit of " + maxAppsPerTenant + " active applications");
        }
    }

    private List<String> normalizeSources(List<String> requested) {
        if (requested == null || requested.isEmpty()) {
            return List.of("SBA");
        }
        Set<String> out = new LinkedHashSet<>();
        for (String s : requested) {
            String v = s == null ? "" : s.trim().toUpperCase();
            if (!ALLOWED_SOURCES.contains(v)) {
                throw new Invalid("Unknown source '" + s + "'. Allowed: SBA, SPLUNK, CLOUDFOUNDRY");
            }
            if ("DEMO".equals(v) && !allowDemoSource) {
                throw new Invalid("Source DEMO is only available in the local profile");
            }
            out.add(v);
        }
        return List.copyOf(out);
    }

    private static void requireSplunkIndex(Collection<String> sources, String splunkIndex) {
        if (sources.contains(SOURCE_SPLUNK) && (splunkIndex == null || splunkIndex.isBlank())) {
            throw new Invalid("splunkIndex is required when SPLUNK is a source");
        }
    }

    private static Map<String, Object> snapshot(AppRegistration r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("errorThreshold", r.getErrorThreshold());
        m.put("windowMinutes", r.getWindowMinutes());
        m.put("cooldownMinutes", r.getCooldownMinutes());
        m.put("sources", r.sourceSet().stream().sorted().toList());
        m.put("splunkIndex", r.getSplunkIndex());
        m.put("cfAppGuid", r.getCfAppGuid());
        m.put("active", r.isActive());
        return m;
    }

    private void audit(AppRegistration reg, String action, Actor actor, Map<String, Object> details) {
        var a = new RegistrationAudit();
        a.setRegistrationId(reg.getId());
        a.setTenantId(reg.getTenantId());
        a.setAppName(reg.getAppName());
        a.setAction(action);
        a.setActor(actor.name());
        try {
            a.setDetails(mapper.writeValueAsString(details));
        } catch (JacksonException e) {
            a.setDetails("{}");
        }
        auditRepository.save(a);
    }

    private void count(String action) {
        meters.counter("opsmate.registration.changes", "action", action).increment();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    static String encodeCursor(String appName) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(appName.getBytes(StandardCharsets.UTF_8));
    }

    private static String decodeCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            return new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new Invalid("Malformed cursor");
        }
    }
}
