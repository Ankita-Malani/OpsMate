package com.opsmate.eventingest;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

interface RawEventRepository extends JpaRepository<RawEvent, UUID> {

    boolean existsByEventId(String eventId);

    @Modifying
    @Query("delete from RawEvent r where r.receivedAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") Instant cutoff);

    @Query("select coalesce(sum(r.errorDelta), 0) from RawEvent r where r.appName = :app and r.receivedAt >= :since")
    long sumErrorDelta(@Param("app") String app, @Param("since") Instant since);

    List<RawEvent> findTop20ByAppNameAndReceivedAtAfterOrderByReceivedAtDesc(String appName, Instant since);
}
