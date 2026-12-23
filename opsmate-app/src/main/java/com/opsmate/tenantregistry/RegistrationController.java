package com.opsmate.tenantregistry;

import com.opsmate.common.TenantAccess;
import com.opsmate.tenantregistry.RegistrationDtos.AuditEntryResponse;
import com.opsmate.tenantregistry.RegistrationDtos.PageResult;
import com.opsmate.tenantregistry.RegistrationDtos.RegistrationRequest;
import com.opsmate.tenantregistry.RegistrationDtos.RegistrationResponse;
import com.opsmate.tenantregistry.RegistrationDtos.UpdateRequest;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/registrations")
@RequiredArgsConstructor
@Tag(name = "Tenant registry",
        description = "Onboard and configure monitored applications (thresholds, window, cooldown, sources)")
class RegistrationController {

    private final RegistrationService service;

    @PostMapping
    ResponseEntity<RegistrationResponse> register(@Valid @RequestBody RegistrationRequest request, Authentication auth) {
        RegistrationResponse created = service.register(TenantAccess.actorOf(auth), request);
        var location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{registration-id}")
                .buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping
    PageResult<RegistrationResponse> list(@RequestParam(name = "tenant_id", required = false) String tenantId,
                                          @RequestParam(required = false) Boolean active,
                                          @RequestParam(required = false) Integer limit,
                                          @RequestParam(required = false) String cursor,
                                          Authentication auth) {
        return service.list(TenantAccess.actorOf(auth), tenantId, active, limit, cursor);
    }

    @GetMapping("/{registration-id}")
    RegistrationResponse get(@PathVariable("registration-id") UUID id, Authentication auth) {
        return service.get(TenantAccess.actorOf(auth), id);
    }

    @PatchMapping("/{registration-id}")
    RegistrationResponse update(@PathVariable("registration-id") UUID id, @Valid @RequestBody UpdateRequest request,
                                Authentication auth) {
        return service.update(TenantAccess.actorOf(auth), id, request);
    }

    @GetMapping("/{registration-id}/audit-entries")
    List<AuditEntryResponse> auditEntries(@PathVariable("registration-id") UUID id, Authentication auth) {
        return service.auditEntries(TenantAccess.actorOf(auth), id);
    }
}
