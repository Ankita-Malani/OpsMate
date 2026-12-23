package com.opsmate.remediation;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

/**
 * Approval API for the UI. The human verdict is modelled as a resource (Zalando: no action verbs in URLs):
 * {@code PUT /remediations/{remediation-id}/decision}. The approver is the authenticated principal
 * (see common.SecurityConfig); only APPROVER/ADMIN roles can reach the decision endpoint.
 */
@RestController
@RequestMapping("/remediations")
@RequiredArgsConstructor
@Tag(name = "Remediations", description = "Proposed remediations and the human approval decision")
class RemediationController {

    private final RemediationService service;

    @GetMapping
    List<RemediationResponse> list(@RequestParam(required = false) RemediationStatus status) {
        return service.list(status);
    }

    @GetMapping("/{remediation-id}")
    RemediationResponse get(@PathVariable("remediation-id") UUID id) {
        return service.get(id);
    }

    @PutMapping("/{remediation-id}/decision")
    RemediationResponse decide(@PathVariable("remediation-id") UUID id, @Valid @RequestBody DecisionRequest request,
                           Authentication auth) {
        return switch (request.decision()) {
            case APPROVED -> service.approve(id, auth.getName());
            case REJECTED -> service.reject(id, auth.getName());
        };
    }

    @ExceptionHandler(NoSuchElementException.class)
    ProblemDetail notFound(NoSuchElementException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    ProblemDetail conflict(IllegalStateException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }
}
