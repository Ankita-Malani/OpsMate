package com.opsmate.tenantregistry;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Domain errors of the registry. Mapped to HTTP statuses in RegistrationErrorHandler. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class RegistrationExceptions {

    /** Also used for "exists but belongs to another tenant": callers must not learn that it exists. */
    static class NotFound extends RuntimeException {
        NotFound(String message) {
            super(message);
        }
    }

    /** Duplicate appName, stale version, quota reached. */
    static class Conflict extends RuntimeException {
        Conflict(String message) {
            super(message);
        }
    }

    /** Cross-field or business-rule violation that bean validation cannot express. */
    static class Invalid extends RuntimeException {
        Invalid(String message) {
            super(message);
        }
    }
}
