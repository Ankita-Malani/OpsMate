package com.opsmate.sba;

import de.codecentric.boot.admin.server.domain.entities.Instance;
import de.codecentric.boot.admin.server.domain.entities.InstanceRepository;
import de.codecentric.boot.admin.server.domain.events.InstanceEvent;
import de.codecentric.boot.admin.server.domain.events.InstanceStatusChangedEvent;
import de.codecentric.boot.admin.server.domain.values.StatusInfo;
import de.codecentric.boot.admin.server.notify.AbstractStatusChangeNotifier;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Environment / deployment failures: an instance's health flipped to DOWN / OFFLINE / OUT_OF_SERVICE.
 * (Function failures that leave health UP are handled by {@link ExceptionMetricsWatcher}.)
 */
@Component
public class KafkaFailureNotifier extends AbstractStatusChangeNotifier {

    private static final Set<String> FAILING = Set.of(
            StatusInfo.STATUS_DOWN, StatusInfo.STATUS_OFFLINE, StatusInfo.STATUS_OUT_OF_SERVICE);

    private final FailureEventPublisher publisher;

    public KafkaFailureNotifier(InstanceRepository repository, FailureEventPublisher publisher) {
        super(repository);
        this.publisher = publisher;
    }

    @Override
    protected boolean shouldNotify(InstanceEvent event, Instance instance) {
        return super.shouldNotify(event, instance)
                && event instanceof InstanceStatusChangedEvent changed
                && FAILING.contains(changed.getStatusInfo().getStatus());
    }

    @Override
    protected Mono<Void> doNotify(InstanceEvent event, Instance instance) {
        return Mono.fromRunnable(() -> {
            var changed = (InstanceStatusChangedEvent) event;
            publisher.publish(
                    instance.getRegistration().getName(),
                    instance.getId().getValue(),
                    changed.getStatusInfo().getStatus(),
                    0,
                    List.of(),
                    Map.copyOf(changed.getStatusInfo().getDetails()));
        });
    }
}
