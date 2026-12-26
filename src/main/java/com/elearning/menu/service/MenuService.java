package com.elearning.menu.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.menu.dto.MenuDtos.*;
import com.elearning.menu.entity.SectionModule;
import com.elearning.menu.entity.Submodule;
import com.elearning.menu.entity.SystemModule;
import com.elearning.menu.repository.SectionModuleRepository;
import com.elearning.menu.repository.SubmoduleRepository;
import com.elearning.menu.repository.SystemModuleRepository;
import com.elearning.rbac.entity.Permission;
import com.elearning.rbac.entity.Role;
import com.elearning.rbac.repository.PermissionRepository;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MenuService {
    private final SectionModuleRepository sectionRepository;
    private final SystemModuleRepository moduleRepository;
    private final SubmoduleRepository submoduleRepository;
    private final PermissionRepository permissionRepository;
    private final UserRepository userRepository;

    /**
     * The sidebar for the signed-in user: items assigned to any of their roles (role_menus), active,
     * in an active section, and whose accessName (if set) is one of the user's permissions.
     */
    @Transactional(readOnly = true)
    public List<SectionResponse> myMenu(String email) {
        User user = userRepository.findWithAuthoritiesByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        Set<String> permissions = user.getRoles().stream()
                .flatMap(r -> r.getPermissions().stream())
                .filter(Permission::isActive)
                .map(Permission::getName)
                .collect(Collectors.toSet());

        Map<Long, SystemModule> visible = new HashMap<>();
        for (Role role : user.getRoles()) {
            for (SystemModule m : role.getMenus()) {
                if (m.isActive() && m.getSectionModule().isStatus() && allowed(m.getAccessName(), permissions) && com.elearning.tenant.TenantUrls.menuVisible(m.getSlugname())) {
                    visible.put(m.getId(), m);
                }
            }
        }

        Map<SectionModule, List<SystemModule>> bySection = visible.values().stream()
                .collect(Collectors.groupingBy(SystemModule::getSectionModule));

        return bySection.entrySet().stream()
                .sorted(Comparator.comparingInt(e -> e.getKey().getSortOrder()))
                .map(e -> SectionResponse.from(e.getKey(), e.getValue().stream()
                        .sorted(Comparator.comparingInt(SystemModule::getSortOrder))
                        .map(m -> ModuleResponse.from(m, m.getChildren().stream()
                                .filter(s -> s.isActive() && allowed(s.getAccessName(), permissions))
                                .map(SubmoduleResponse::from)
                                .toList()))
                        .toList()))
                .toList();
    }

    /** Full menu tree, including inactive items, for the menu admin screen. */
    @Transactional(readOnly = true)
    public List<SectionResponse> fullTree() {
        return sectionRepository.findAllByOrderBySortOrderAsc().stream()
                .map(s -> SectionResponse.from(s, s.getChildren().stream()
                        .map(m -> ModuleResponse.from(m, m.getChildren().stream().map(SubmoduleResponse::from).toList()))
                        .toList()))
                .toList();
    }

    // ---------- sections ----------

    @Transactional
    public SectionResponse createSection(SectionRequest request) {
        SectionModule section = new SectionModule();
        applySection(section, request);
        return SectionResponse.from(sectionRepository.save(section), List.of());
    }

    @Transactional
    public SectionResponse updateSection(Long id, SectionRequest request) {
        SectionModule section = findSection(id);
        applySection(section, request);
        return SectionResponse.from(section, List.of());
    }

    @Transactional
    public void deleteSection(Long id) {
        SectionModule section = findSection(id);
        if (moduleRepository.existsBySectionModuleId(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Section still has menu items");
        }
        sectionRepository.delete(section);
    }

    // ---------- modules ----------

    @Transactional
    public ModuleResponse createModule(ModuleRequest request) {
        if (moduleRepository.existsBySlugname(request.slugname().trim())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Slugname already used");
        }
        SystemModule module = new SystemModule();
        applyModule(module, request);
        return ModuleResponse.from(moduleRepository.save(module), List.of());
    }

    @Transactional
    public ModuleResponse updateModule(Long id, ModuleRequest request) {
        SystemModule module = findModule(id);
        if (moduleRepository.existsBySlugnameAndIdNot(request.slugname().trim(), id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Slugname already used");
        }
        applyModule(module, request);
        return ModuleResponse.from(module, module.getChildren().stream().map(SubmoduleResponse::from).toList());
    }

    @Transactional
    public void deleteModule(Long id) {
        moduleRepository.delete(findModule(id));
    }

    // ---------- submodules ----------

    @Transactional
    public SubmoduleResponse createSubmodule(SubmoduleRequest request) {
        Submodule sub = new Submodule();
        applySubmodule(sub, request);
        return SubmoduleResponse.from(submoduleRepository.save(sub));
    }

    @Transactional
    public SubmoduleResponse updateSubmodule(Long id, SubmoduleRequest request) {
        Submodule sub = submoduleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Submodule not found"));
        applySubmodule(sub, request);
        return SubmoduleResponse.from(sub);
    }

    @Transactional
    public void deleteSubmodule(Long id) {
        Submodule sub = submoduleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Submodule not found"));
        sub.getModule().getChildren().remove(sub);
        submoduleRepository.delete(sub);
    }

    // ---------- helpers ----------

    private static boolean allowed(String accessName, Set<String> permissions) {
        if (!com.elearning.tenant.TenantUrls.visible(accessName)) return false;
        return accessName == null || accessName.isBlank() || permissions.contains(accessName);
    }

    private void applySection(SectionModule s, SectionRequest r) {
        s.setName(r.name().trim());
        s.setColor(r.color() == null ? "" : r.color());
        s.setSortOrder(r.sortOrder());
        s.setStatus(r.status() == null || r.status());
    }

    private void applyModule(SystemModule m, ModuleRequest r) {
        m.setSectionModule(findSection(r.sectionModuleId()));
        m.setName(r.name().trim());
        m.setSlugname(r.slugname().trim());
        m.setIcon(r.icon() == null ? "" : r.icon());
        m.setDescription(r.description());
        m.setAccessName(checkAccessName(r.accessName()));
        m.setSortOrder(r.sortOrder());
        m.setActive(r.active() == null || r.active());
    }

    private void applySubmodule(Submodule s, SubmoduleRequest r) {
        s.setModule(findModule(r.moduleId()));
        s.setName(r.name().trim());
        s.setIcon(r.icon() == null ? "" : r.icon());
        s.setRoute(r.route().trim());
        s.setAccessName(checkAccessName(r.accessName()));
        s.setSortOrder(r.sortOrder());
        s.setActive(r.active() == null || r.active());
    }

    /** An accessName must be an existing permission, otherwise nobody could ever see the item. */
    private String checkAccessName(String accessName) {
        if (accessName == null || accessName.isBlank()) return null;
        String name = accessName.trim();
        if (!permissionRepository.existsByName(name)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown permission: " + name);
        }
        return name;
    }

    private SectionModule findSection(Long id) {
        return sectionRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Section not found"));
    }

    private SystemModule findModule(Long id) {
        return moduleRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Menu item not found"));
    }
}
