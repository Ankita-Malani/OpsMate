package com.opsmate;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Each direct sub-package (common, tenantregistry, eventingest, appdatasource, anomalydetection, knowledge,
 * analysis, remediation, incidentapi, notification) is a Spring Modulith application module. Modules talk through
 * Spring events or each other's public (root-package) types only; ModularityTest verifies this.
 * Inside a module: controller -> service -> repository -> JPA entity (domain rules live in the entity/service).
 */
@SpringBootApplication
@EnableAsync        // required for @ApplicationModuleListener
@EnableScheduling
public class OpsMateApplication {
    public static void main(String[] args) {
        SpringApplication.run(OpsMateApplication.class, args);
    }
}
