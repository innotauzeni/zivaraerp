package com.elearning.tenant;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/platform/schools")
@PreAuthorize("hasAuthority('platform.manage')")
@Tag(name = "Platform: schools", description = "Schools and companies running on this installation (platform administrators only)")
public class PlatformController {
    private final PlatformService service;

    public PlatformController(PlatformService service) {
        this.service = service;
    }

    @GetMapping
    public PlatformService.Overview list() {
        return service.list();
    }

    @GetMapping("/{id}")
    public PlatformService.SchoolView get(@PathVariable Long id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PlatformService.Created create(@Valid @RequestBody PlatformService.CreateRequest request) {
        return service.create(request);
    }

    @PutMapping("/{id}")
    public PlatformService.SchoolView update(@PathVariable Long id, @Valid @RequestBody PlatformService.UpdateRequest request) {
        return service.update(id, request);
    }

    @PostMapping("/{id}/suspend")
    public PlatformService.SchoolView suspend(@PathVariable Long id) {
        return service.setStatus(id, false);
    }

    @PostMapping("/{id}/activate")
    public PlatformService.SchoolView activate(@PathVariable Long id) {
        return service.setStatus(id, true);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, @RequestParam String confirm) {
        service.delete(id, confirm);
    }

    /** Plain map so the platform's own code is visible to the front end. */
    @GetMapping("/info")
    public Map<String, Object> info() {
        return Map.of("isPlatform", TenantContext.isDefault(), "code", TenantContext.code());
    }
}
