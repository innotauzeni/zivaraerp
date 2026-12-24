package com.elearning.menu.controller;

import com.elearning.menu.dto.MenuDtos.*;
import com.elearning.menu.service.MenuService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/menus")
public class MenuController {
    private final MenuService menuService;

    /** Sidebar for the signed-in user, built from their roles and permissions. */
    @GetMapping("/me")
    public List<SectionResponse> myMenu(Authentication auth) {
        return menuService.myMenu(auth.getName());
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('menus.manage','roles.manage')")
    public List<SectionResponse> fullTree() {
        return menuService.fullTree();
    }

    @PostMapping("/sections")
    @PreAuthorize("hasAuthority('menus.manage')")
    public ResponseEntity<SectionResponse> createSection(@Valid @RequestBody SectionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(menuService.createSection(request));
    }

    @PutMapping("/sections/{id}")
    @PreAuthorize("hasAuthority('menus.manage')")
    public SectionResponse updateSection(@PathVariable Long id, @Valid @RequestBody SectionRequest request) {
        return menuService.updateSection(id, request);
    }

    @DeleteMapping("/sections/{id}")
    @PreAuthorize("hasAuthority('menus.manage')")
    public ResponseEntity<Void> deleteSection(@PathVariable Long id) {
        menuService.deleteSection(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/modules")
    @PreAuthorize("hasAuthority('menus.manage')")
    public ResponseEntity<ModuleResponse> createModule(@Valid @RequestBody ModuleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(menuService.createModule(request));
    }

    @PutMapping("/modules/{id}")
    @PreAuthorize("hasAuthority('menus.manage')")
    public ModuleResponse updateModule(@PathVariable Long id, @Valid @RequestBody ModuleRequest request) {
        return menuService.updateModule(id, request);
    }

    @DeleteMapping("/modules/{id}")
    @PreAuthorize("hasAuthority('menus.manage')")
    public ResponseEntity<Void> deleteModule(@PathVariable Long id) {
        menuService.deleteModule(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/submodules")
    @PreAuthorize("hasAuthority('menus.manage')")
    public ResponseEntity<SubmoduleResponse> createSubmodule(@Valid @RequestBody SubmoduleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(menuService.createSubmodule(request));
    }

    @PutMapping("/submodules/{id}")
    @PreAuthorize("hasAuthority('menus.manage')")
    public SubmoduleResponse updateSubmodule(@PathVariable Long id, @Valid @RequestBody SubmoduleRequest request) {
        return menuService.updateSubmodule(id, request);
    }

    @DeleteMapping("/submodules/{id}")
    @PreAuthorize("hasAuthority('menus.manage')")
    public ResponseEntity<Void> deleteSubmodule(@PathVariable Long id) {
        menuService.deleteSubmodule(id);
        return ResponseEntity.noContent().build();
    }
}
