package com.opsmate.remediation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface RemediationRepository extends JpaRepository<Remediation, UUID> {

    List<Remediation> findAllByOrderByProposedAtDesc();

    List<Remediation> findByStatusOrderByProposedAtDesc(RemediationStatus status);

    List<Remediation> findByInvestigationIdOrderByProposedAtDesc(UUID investigationId);
}
