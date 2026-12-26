package com.elearning.parent;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@Tag(name = "Parents", description = "Parents and guardians following learners' progress and marks")
public class ParentController {
    private final ParentService service;

    public ParentController(ParentService service) {
        this.service = service;
    }

    // learner side
    @PostMapping("/me/parent-code")
    public ParentService.LinkCode code(Authentication auth) {
        return service.createCode(auth.getName());
    }

    @GetMapping("/me/parents")
    public List<ParentService.Person> parents(Authentication auth) {
        return service.myParents(auth.getName());
    }

    @DeleteMapping("/me/parents/{parentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeParent(Authentication auth, @PathVariable Long parentId) {
        service.removeParent(auth.getName(), parentId);
    }

    // parent side
    @PostMapping("/parent/children")
    @PreAuthorize("hasAuthority('children.view')")
    public ParentService.ChildSummary link(Authentication auth, @RequestBody Map<String, String> body) {
        return service.link(auth.getName(), body.get("code"));
    }

    @GetMapping("/parent/children")
    @PreAuthorize("hasAuthority('children.view')")
    public List<ParentService.ChildSummary> children(Authentication auth) {
        return service.children(auth.getName());
    }

    @GetMapping("/parent/children/{childId}")
    @PreAuthorize("hasAuthority('children.view')")
    public ParentService.ChildDetail child(Authentication auth, @PathVariable Long childId) {
        return service.child(auth.getName(), childId);
    }

    @DeleteMapping("/parent/children/{childId}")
    @PreAuthorize("hasAuthority('children.view')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeChild(Authentication auth, @PathVariable Long childId) {
        service.removeChild(auth.getName(), childId);
    }
}
