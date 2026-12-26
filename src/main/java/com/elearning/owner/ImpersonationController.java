package com.elearning.owner;

import java.util.List;
import java.util.Map;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;

@RestController
@PreAuthorize("hasAuthority('users.impersonate')")
@Tag(name = "System owner", description = "Sign in as another user (system owners only); every use is logged")
public class ImpersonationController {
    private final ImpersonationService service;

    public ImpersonationController(ImpersonationService service) {
        this.service = service;
    }

    @PostMapping("/admin/impersonate/{userId}")
    public ImpersonationService.Started start(@PathVariable Long userId, Authentication auth, HttpServletRequest http,
                                              @RequestBody(required = false) Map<String, String> body) {
        return service.start(userId, auth.getName(), body == null ? null : body.get("reason"), http.getRemoteAddr());
    }

    @PostMapping("/platform/schools/{schoolId}/impersonate")
    @PreAuthorize("hasAuthority('platform.manage') and hasAuthority('users.impersonate')")
    public ImpersonationService.Started startInSchool(@PathVariable Long schoolId, Authentication auth, HttpServletRequest http,
                                                      @RequestBody(required = false) Map<String, String> body) {
        return service.startInSchool(schoolId, body == null ? null : body.get("email"), auth.getName(),
                body == null ? null : body.get("reason"), http.getRemoteAddr());
    }

    @GetMapping("/admin/impersonations")
    public List<ImpersonationService.LogEntry> log(@RequestParam(defaultValue = "100") int limit) {
        return service.log(limit);
    }
}
