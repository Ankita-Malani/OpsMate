package com.opsmate.remediation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RemediationServiceTest {

    private RemediationRepository repository;
    private RemediationExecutor executor;
    private RemediationService service;

    @BeforeEach
    void setUp() {
        repository = mock(RemediationRepository.class);
        executor = mock(RemediationExecutor.class);
        when(repository.save(any(Remediation.class))).thenAnswer(i -> i.getArgument(0));
        service = new RemediationService(repository, executor);
    }

    private Remediation proposed() {
        var r = new Remediation();
        r.setAction(RemediationAction.RESTART_APP);
        r.setAppName("payments-service");
        when(repository.findById(r.getId())).thenReturn(Optional.of(r));
        return r;
    }

    @Test
    void approveExecutesAndRecordsApprover() {
        var r = proposed();
        when(executor.execute(r)).thenReturn("DRY-RUN restart");

        var done = service.approve(r.getId(), "alice");

        assertEquals(RemediationStatus.SUCCEEDED, done.status());
        assertEquals("alice", done.decidedBy());
        assertEquals("DRY-RUN restart", done.result());
        assertNotNull(done.executedAt());
    }

    @Test
    void executorFailureEndsInFailedNotException() {
        var r = proposed();
        when(executor.execute(r)).thenThrow(new RuntimeException("cf api down"));

        var done = service.approve(r.getId(), "alice");

        assertEquals(RemediationStatus.FAILED, done.status());
        assertEquals("FAILED: cf api down", done.result());
    }

    @Test
    void rejectedRemediationNeverExecutes() {
        var r = proposed();

        var done = service.reject(r.getId(), "bob");

        assertEquals(RemediationStatus.REJECTED, done.status());
        assertEquals("bob", done.decidedBy());
        verify(executor, never()).execute(any());
    }

    @Test
    void cannotDecideTwice() {
        var r = proposed();
        r.setStatus(RemediationStatus.SUCCEEDED);

        assertThrows(IllegalStateException.class, () -> service.approve(r.getId(), "alice"));
        assertThrows(IllegalStateException.class, () -> service.reject(r.getId(), "alice"));
        verify(executor, never()).execute(any());
    }

    @Test
    void unknownIdIsNotFound() {
        when(repository.findById(any(UUID.class))).thenReturn(Optional.empty());
        assertThrows(NoSuchElementException.class, () -> service.get(UUID.randomUUID()));
    }
}
