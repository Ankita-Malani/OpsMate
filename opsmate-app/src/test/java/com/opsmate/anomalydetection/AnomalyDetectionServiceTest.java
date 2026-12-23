package com.opsmate.anomalydetection;

import tools.jackson.databind.ObjectMapper;
import com.opsmate.appdatasource.ConnectorRegistry;
import com.opsmate.common.ErrorStats;
import com.opsmate.eventingest.FailureReceived;
import com.opsmate.tenantregistry.AppRegistration;
import com.opsmate.tenantregistry.RegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AnomalyDetectionServiceTest {

    private RegistrationService registrations;
    private ConnectorRegistry connectors;
    private AnomalyEventRepository repository;
    private ApplicationEventPublisher events;
    private AnomalyDetectionService service;
    private AppRegistration app;

    @BeforeEach
    void setUp() {
        registrations = mock(RegistrationService.class);
        connectors = mock(ConnectorRegistry.class);
        repository = mock(AnomalyEventRepository.class);
        events = mock(ApplicationEventPublisher.class);
        service = new AnomalyDetectionService(registrations, connectors, repository, events, new ObjectMapper(), 5);

        app = new AppRegistration();
        app.setTenantId("acme");
        app.setAppName("payments-service");
        app.setErrorThreshold(10);
        app.setWindowMinutes(15);
        app.setCooldownMinutes(30);
        when(registrations.findActive("payments-service")).thenReturn(Optional.of(app));
    }

    private void reportErrors(long count) {
        when(connectors.statsFor(any(AppRegistration.class), eq(Duration.ofMinutes(15))))
                .thenReturn(List.of(new ErrorStats("SBA", count, List.of())));
    }

    @Test
    void unregisteredAppIsIgnored() {
        when(registrations.findActive("ghost")).thenReturn(Optional.empty());

        service.evaluateFailure(new FailureReceived("e1", "ghost", "EXCEPTIONS"));

        verify(repository, never()).save(any());
        verify(events, never()).publishEvent(any());
    }

    @Test
    void errorsAboveThresholdPublishMajorAnomaly() {
        reportErrors(11);

        service.evaluateFailure(new FailureReceived("e1", "payments-service", "EXCEPTIONS"));

        var captor = ArgumentCaptor.forClass(MajorAnomalyDetected.class);
        verify(events).publishEvent(captor.capture());
        assertThat(captor.getValue().errorCount()).isEqualTo(11);
        assertThat(captor.getValue().tenantId()).isEqualTo("acme");
        verify(repository).save(any(AnomalyEvent.class));
    }

    @Test
    void errorsEqualToThresholdAreNotMajor() {
        reportErrors(10);

        service.evaluateFailure(new FailureReceived("e1", "payments-service", "EXCEPTIONS"));

        verify(repository).save(any(AnomalyEvent.class));
        verify(events, never()).publishEvent(any());
    }

    @Test
    void healthFailureAddsTheConfiguredWeight() {
        reportErrors(6); // 6 + down weight 5 = 11 > 10

        service.evaluateFailure(new FailureReceived("e1", "payments-service", "DOWN"));

        var captor = ArgumentCaptor.forClass(MajorAnomalyDetected.class);
        verify(events).publishEvent(captor.capture());
        assertThat(captor.getValue().errorCount()).isEqualTo(11);
        assertThat(captor.getValue().stats()).extracting(ErrorStats::source).contains("HEALTH:DOWN");
    }

    @Test
    void functionFailureDoesNotGetTheHealthWeight() {
        reportErrors(6);

        service.evaluateFailure(new FailureReceived("e1", "payments-service", "EXCEPTIONS"));

        verify(events, never()).publishEvent(any());
    }

    @Test
    void appInCooldownIsSkipped() {
        when(repository.existsByAppNameAndMajorTrueAndCreatedAtAfter(eq("payments-service"), any(Instant.class))).thenReturn(true);
        reportErrors(50);

        service.evaluateFailure(new FailureReceived("e1", "payments-service", "EXCEPTIONS"));

        verify(repository, never()).save(any());
        verify(events, never()).publishEvent(any());
    }
}
