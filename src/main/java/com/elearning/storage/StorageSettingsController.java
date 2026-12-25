package com.elearning.storage;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/admin/storage")
@PreAuthorize("hasAuthority('settings.manage')")
@Tag(name = "File storage", description = "Where this school's videos, images and documents are stored")
public class StorageSettingsController {
    private final StorageSettingsService service;

    public StorageSettingsController(StorageSettingsService service) {
        this.service = service;
    }

    @GetMapping
    public StorageSettingsService.View get() {
        return service.get();
    }

    @PutMapping
    public StorageSettingsService.View save(@Valid @RequestBody StorageSettingsService.Request request) {
        return service.save(request);
    }

    @PostMapping("/test")
    public StorageSettingsService.TestResult test(@Valid @RequestBody StorageSettingsService.Request request) {
        return service.test(request);
    }

    @GetMapping("/copy")
    public StorageSettingsService.CopyStatus copy() {
        return service.copyStatus();
    }
}
