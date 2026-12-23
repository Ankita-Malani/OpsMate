package com.opsmate;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

class ModularityTest {

    private final ApplicationModules modules = ApplicationModules.of(OpsMateApplication.class);

    /** Fails the build on cycles or access to another module's internals. */
    @Test
    void verifiesModuleStructure() {
        modules.verify();
    }

    /** Generates PlantUML component diagrams into target/spring-modulith-docs. */
    @Test
    void writeDocumentation() {
        new Documenter(modules).writeModulesAsPlantUml();
    }
}

