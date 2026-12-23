package com.opsmate.tenantregistry;

import tools.jackson.databind.ObjectMapper;
import com.opsmate.common.Actor;
import com.opsmate.tenantregistry.RegistrationDtos.RegistrationRequest;
import com.opsmate.tenantregistry.RegistrationDtos.UpdateRequest;
import com.opsmate.tenantregistry.RegistrationExceptions.Conflict;
import com.opsmate.tenantregistry.RegistrationExceptions.Invalid;
import com.opsmate.tenantregistry.RegistrationExceptions.NotFound;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RegistrationServiceTest {

    private final Actor admin = new Actor("root", true, null);
    private final Actor acme = new Actor("alice", false, "acme");

    private AppRegistrationRepository repository;
    private RegistrationAuditRepository audit;
    private ApplicationEventPublisher events;
    private RegistrationService service;

    @BeforeEach
    void setUp() {
        repository = mock(AppRegistrationRepository.class);
        audit = mock(RegistrationAuditRepository.class);
        events = mock(ApplicationEventPublisher.class);
        when(repository.saveAndFlush(any(AppRegistration.class))).thenAnswer(i -> i.getArgument(0));
        service = new RegistrationService(repository, audit, events, new ObjectMapper(), new SimpleMeterRegistry(), 2, false);
    }

    private static RegistrationRequest request(String tenant, String app, List<String> sources, String splunkIndex) {
        return new RegistrationRequest(tenant, app, 5, null, null, sources, splunkIndex, null);
    }

    private AppRegistration existing(String tenant, String app, long version) {
        var r = new AppRegistration();
        r.setId(UUID.randomUUID());
        r.setTenantId(tenant);
        r.setAppName(app);
        r.setSources("SBA");
        r.setErrorThreshold(5);
        r.setWindowMinutes(15);
        r.setCooldownMinutes(30);
        r.setVersion(version);
        when(repository.findById(r.getId())).thenReturn(Optional.of(r));
        return r;
    }

    @Test
    void registerAppliesDefaultsAuditsAndPublishesEvent() {
        var created = service.register(acme, request("acme", "payments-service", null, null));

        assertEquals(List.of("SBA"), created.sources());
        assertEquals(15, created.windowMinutes());
        assertEquals(30, created.cooldownMinutes());
        assertEquals("alice", created.createdBy());
        verify(events).publishEvent(any(AppRegistered.class));
        verify(audit).save(any(RegistrationAudit.class));
    }

    @Test
    void tenantUserCannotRegisterForAnotherTenant() {
        assertThrows(AccessDeniedException.class, () -> service.register(acme, request("globex", "x-service", null, null)));
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void adminMayRegisterForAnyTenant() {
        service.register(admin, request("globex", "orders-service", null, null));
        verify(repository).saveAndFlush(any(AppRegistration.class));
    }

    @Test
    void duplicateAppNameIsRejectedWithoutRevealingOwner() {
        var owned = existing("globex", "payments-service", 0);
        when(repository.findByAppName("payments-service")).thenReturn(Optional.of(owned));

        var e = assertThrows(Conflict.class, () -> service.register(acme, request("acme", "payments-service", null, null)));
        assertFalse(e.getMessage().contains("globex"));
    }

    @Test
    void quotaIsEnforcedPerTenant() {
        when(repository.countByTenantIdAndActiveTrue("acme")).thenReturn(2L);
        assertThrows(Conflict.class, () -> service.register(acme, request("acme", "one-more", null, null)));
    }

    @Test
    void unknownAndDemoSourcesAreRejected() {
        assertThrows(Invalid.class, () -> service.register(acme, request("acme", "a1", List.of("NOPE"), null)));
        assertThrows(Invalid.class, () -> service.register(acme, request("acme", "a2", List.of("DEMO"), null)));
    }

    @Test
    void splunkNeedsAnIndex() {
        assertThrows(Invalid.class, () -> service.register(acme, request("acme", "a3", List.of("SBA", "SPLUNK"), null)));
        var ok = service.register(acme, request("acme", "a4", List.of("sba", "splunk"), "payments"));
        assertEquals(List.of("SBA", "SPLUNK"), ok.sources());
    }

    @Test
    void foreignRegistrationLooksLikeNotFound() {
        var other = existing("globex", "orders-service", 0);
        assertThrows(NotFound.class, () -> service.get(acme, other.getId()));
        assertThrows(NotFound.class, () -> service.update(acme, other.getId(), new UpdateRequest(0L, false, null, null, null, null, null, null)));
    }

    @Test
    void updateWithStaleVersionConflicts() {
        var r = existing("acme", "payments-service", 3);
        var stale = new UpdateRequest(2L, null, 9, null, null, null, null, null);
        assertThrows(Conflict.class, () -> service.update(acme, r.getId(), stale));
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void updateChangesOnlyGivenFieldsAndAudits() {
        var r = existing("acme", "payments-service", 3);
        var res = service.update(acme, r.getId(), new UpdateRequest(3L, null, 9, null, null, null, null, null));

        assertEquals(9, res.errorThreshold());
        assertEquals(15, res.windowMinutes());
        assertEquals("payments-service", res.appName());
        verify(audit).save(any(RegistrationAudit.class));
    }

    @Test
    void noOpUpdateWritesNothing() {
        var r = existing("acme", "payments-service", 3);
        service.update(acme, r.getId(), new UpdateRequest(3L, null, 5, null, null, null, null, null));
        verify(repository, never()).saveAndFlush(any());
        verify(audit, never()).save(any());
    }

    @Test
    void deactivatingThroughUpdatePublishesDeregisteredOnce() {
        var r = existing("acme", "payments-service", 0);
        service.update(acme, r.getId(), new UpdateRequest(0L, false, null, null, null, null, null, null));
        r.setVersion(1L);
        service.update(acme, r.getId(), new UpdateRequest(1L, false, null, null, null, null, null, null));

        assertFalse(r.isActive());
        verify(events, times(1)).publishEvent(any(AppDeregistered.class));
    }

    @Test
    void reactivationCountsAgainstTheQuota() {
        var r = existing("acme", "payments-service", 0);
        r.setActive(false);
        when(repository.countByTenantIdAndActiveTrue("acme")).thenReturn(2L);

        assertThrows(Conflict.class,
                () -> service.update(acme, r.getId(), new UpdateRequest(0L, true, null, null, null, null, null, null)));

        when(repository.countByTenantIdAndActiveTrue("acme")).thenReturn(1L);
        assertTrue(service.update(acme, r.getId(), new UpdateRequest(0L, true, null, null, null, null, null, null)).active());
    }

    @Test
    void listReturnsCursorWhenThereIsAnotherPage() {
        var rows = List.of(existing("acme", "a-service", 0), existing("acme", "b-service", 0), existing("acme", "c-service", 0));
        when(repository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(new PageImpl<>(rows));

        var page = service.list(acme, null, null, 2, null);

        assertEquals(2, page.items().size());
        assertEquals(RegistrationService.encodeCursor("b-service"), page.nextCursor());
    }

    @Test
    void lastPageHasNoCursor() {
        var only = existing("acme", "a-service", 0);
        when(repository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(only)));
        assertNull(service.list(acme, null, null, 2, null).nextCursor());
    }

    @Test
    void malformedCursorIsInvalid() {
        assertThrows(Invalid.class, () -> service.list(acme, null, null, 10, "***not-base64***"));
    }
    @Test
    void listForTenantUserCannotPeekAtAnotherTenant() {
        assertThrows(AccessDeniedException.class, () -> service.list(acme, "globex", null, 20, null));
        assertThrows(AccessDeniedException.class, () -> service.list(new Actor("bob", false, null), null, null, 20, null));
    }
}
