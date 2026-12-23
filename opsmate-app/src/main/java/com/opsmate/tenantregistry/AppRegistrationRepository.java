package com.opsmate.tenantregistry;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;
import java.util.UUID;

interface AppRegistrationRepository extends JpaRepository<AppRegistration, UUID>, JpaSpecificationExecutor<AppRegistration> {

    Optional<AppRegistration> findByAppName(String appName);

    Optional<AppRegistration> findByAppNameAndActiveTrue(String appName);

    long countByTenantIdAndActiveTrue(String tenantId);
}
