package com.opsmate.analysis;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface InvestigationRepository extends JpaRepository<Investigation, UUID> {

    List<Investigation> findAllByOrderByCreatedAtDesc(Pageable page);

    List<Investigation> findByAppNameOrderByCreatedAtDesc(String appName, Pageable page);
}
