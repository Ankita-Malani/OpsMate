package com.opsmate.eventingest;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

/** Keeps the raw_event table small: deletes rows older than opsmate.raw-event-retention-days. */
@Slf4j
@Component
@RequiredArgsConstructor
class RawEventRetention {

    private final RawEventRepository repository;
    @Value("${opsmate.raw-event-retention-days:7}")
    private final int retentionDays;

    @Scheduled(cron = "0 0 * * * *")
    @Transactional
    void purge() {
        int deleted = repository.deleteOlderThan(Instant.now().minus(Duration.ofDays(retentionDays)));
        if (deleted > 0) {
            log.info("Purged {} raw events older than {} days", deleted, retentionDays);
        }
    }
}
