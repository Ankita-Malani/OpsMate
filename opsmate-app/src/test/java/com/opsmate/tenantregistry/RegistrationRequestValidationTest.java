package com.opsmate.tenantregistry;

import com.opsmate.tenantregistry.RegistrationDtos.RegistrationRequest;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegistrationRequestValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void validRequestPasses() {
        var r = new RegistrationRequest("acme", "payments-service", 10, 15, 30, List.of("SBA"), null,
                "123e4567-e89b-12d3-a456-426614174000");
        assertTrue(validator.validate(r).isEmpty());
    }

    @Test
    void badValuesAreReportedPerField() {
        var r = new RegistrationRequest("Acme Corp", "bad name!", 0, 5000, -1, List.of("SBA"), "../etc", "not-a-uuid");
        var fields = validator.validate(r).stream().map(v -> v.getPropertyPath().toString()).sorted().toList();
        assertEquals(List.of("appName", "cfAppGuid", "cooldownMinutes", "errorThreshold", "splunkIndex", "tenantId", "windowMinutes"), fields);
    }
}
