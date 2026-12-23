package com.opsmate.tenantregistry;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface RegistrationAuditRepository extends JpaRepository<RegistrationAudit, UUID> {

    List<RegistrationAudit> findByRegistrationIdOrderByOccurredAtDesc(UUID registrationId, Pageable page);
}
