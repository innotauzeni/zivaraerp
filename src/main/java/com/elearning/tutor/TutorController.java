package com.elearning.tutor;

import java.util.List;
import java.util.Map;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@Tag(name = "Tutors", description = "Find a tutor for extra lessons; tutors accept students with credits bought with coins")
public class TutorController {
    private final TutorService service;

    public TutorController(TutorService service) {
        this.service = service;
    }

    /** The marketplace runs on the main site only. */
    @org.springframework.web.bind.annotation.ModelAttribute
    void platformOnly() {
        if (!com.elearning.tenant.TenantContext.isDefault())
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "The tutor marketplace is on the main site");
    }

    @GetMapping("/tutors")
    public List<TutorService.Tutor> search(@RequestParam(required = false) String q, @RequestParam(required = false) String subject,
                                           @RequestParam(required = false) String classLevel, @RequestParam(required = false) String mode,
                                           @RequestParam(required = false) String location) {
        return service.search(q, subject, classLevel, mode, location);
    }

    @GetMapping("/tutors/{id}")
    public TutorService.Tutor get(@PathVariable Long id) { return service.get(id); }

    @PostMapping("/tutors/{id}/requests")
    public Map<String, Object> request(@PathVariable Long id, @Valid @RequestBody TutorService.NewRequest r, Authentication auth, HttpServletRequest http) {
        String email = auth == null || auth instanceof AnonymousAuthenticationToken ? null : auth.getName();
        return service.request(id, r, email, http.getRemoteAddr());
    }

    @GetMapping("/me/tutor-requests")
    public List<TutorService.StudentRequest> myRequests(Authentication auth) { return service.myRequests(auth.getName()); }

    @GetMapping("/tutoring")
    public TutorService.MyTutoring mine(Authentication auth) { return service.mine(auth.getName()); }

    @PutMapping("/tutoring/profile")
    public TutorService.Tutor save(Authentication auth, @Valid @RequestBody TutorService.ProfileRequest r) { return service.saveProfile(auth.getName(), r); }

    @PostMapping("/tutoring/packages/{id}/buy")
    public TutorService.MyTutoring buy(@PathVariable Long id, Authentication auth) { return service.buyPackage(auth.getName(), id); }

    @PostMapping("/tutoring/requests/{id}/accept")
    public TutorService.Request accept(@PathVariable Long id, Authentication auth) { return service.accept(auth.getName(), id); }

    @PostMapping("/tutoring/requests/{id}/decline")
    public TutorService.Request decline(@PathVariable Long id, Authentication auth) { return service.decline(auth.getName(), id); }

    @GetMapping("/admin/tutor-packages")
    @PreAuthorize("hasAuthority('coins.manage')")
    public List<TutorService.Package> packages() { return service.packages(false); }

    @PostMapping("/admin/tutor-packages")
    @PreAuthorize("hasAuthority('coins.manage')")
    public TutorService.Package create(@Valid @RequestBody TutorService.PackageRequest r) { return service.savePackage(null, r); }

    @PutMapping("/admin/tutor-packages/{id}")
    @PreAuthorize("hasAuthority('coins.manage')")
    public TutorService.Package update(@PathVariable Long id, @Valid @RequestBody TutorService.PackageRequest r) { return service.savePackage(id, r); }
}
