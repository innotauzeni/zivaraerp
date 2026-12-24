package com.elearning.rbac.controller;

import com.elearning.common.dto.IdsRequest;
import com.elearning.rbac.dto.RbacDtos.PermissionResponse;
import com.elearning.rbac.dto.RbacDtos.RoleDetailResponse;
import com.elearning.rbac.dto.RbacDtos.RoleRequest;
import com.elearning.rbac.dto.RbacDtos.RoleResponse;
import com.elearning.rbac.service.RoleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('roles.manage')")
public class RoleController {
    private final RoleService roleService;

    @GetMapping("/permissions")
    public List<PermissionResponse> permissions() {
        return roleService.permissions();
    }

    @GetMapping("/roles")
    @PreAuthorize("hasAnyAuthority('roles.manage','users.manage')")
    public List<RoleResponse> list() {
        return roleService.list();
    }

    @GetMapping("/roles/{id}")
    public RoleDetailResponse get(@PathVariable Long id) {
        return roleService.get(id);
    }

    @PostMapping("/roles")
    public ResponseEntity<RoleDetailResponse> create(@Valid @RequestBody RoleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(roleService.create(request));
    }

    @PutMapping("/roles/{id}")
    public RoleDetailResponse update(@PathVariable Long id, @Valid @RequestBody RoleRequest request) {
        return roleService.update(id, request);
    }

    @DeleteMapping("/roles/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        roleService.delete(id);
        return ResponseEntity.noContent().build();
    }

    /** Replaces the role's permissions. */
    @PutMapping("/roles/{id}/permissions")
    public RoleDetailResponse setPermissions(@PathVariable Long id, @Valid @RequestBody IdsRequest request) {
        return roleService.setPermissions(id, request.ids());
    }

    /** Replaces the sidebar items (system module ids) the role can see. */
    @PutMapping("/roles/{id}/menus")
    public RoleDetailResponse setMenus(@PathVariable Long id, @Valid @RequestBody IdsRequest request) {
        return roleService.setMenus(id, request.ids());
    }
}
