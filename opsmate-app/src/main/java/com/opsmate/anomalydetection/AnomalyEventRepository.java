package com.opsmate.anomalydetection;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

interface AnomalyEventRepository extends JpaRepository<AnomalyEvent, UUID> {

    List<AnomalyEvent> findAllByOrderByCreatedAtDesc(Pageable page);

    List<AnomalyEvent> findByAppNameOrderByCreatedAtDesc(String appName, Pageable page);

    boolean existsByAppNameAndMajorTrueAndCreatedAtAfter(String appName, Instant after);
}
