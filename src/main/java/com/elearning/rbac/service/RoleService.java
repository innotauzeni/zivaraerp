package com.elearning.rbac.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.menu.entity.SystemModule;
import com.elearning.menu.repository.SystemModuleRepository;
import com.elearning.rbac.dto.RbacDtos.PermissionResponse;
import com.elearning.rbac.dto.RbacDtos.RoleDetailResponse;
import com.elearning.rbac.dto.RbacDtos.RoleRequest;
import com.elearning.rbac.dto.RbacDtos.RoleResponse;
import com.elearning.rbac.entity.Permission;
import com.elearning.rbac.entity.Role;
import com.elearning.rbac.entity.RoleNames;
import com.elearning.rbac.repository.PermissionRepository;
import com.elearning.rbac.repository.RoleRepository;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class RoleService {
    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final SystemModuleRepository systemModuleRepository;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public List<RoleResponse> list() {
        return roleRepository.findAllByOrderByNameAsc().stream().map(RoleResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public RoleDetailResponse get(Long id) {
        return RoleDetailResponse.from(find(id));
    }

    @Transactional(readOnly = true)
    public List<PermissionResponse> permissions() {
        return permissionRepository.findAllByOrderByModuleAscNameAsc().stream().map(PermissionResponse::from).toList();
    }

    @Transactional
    public RoleDetailResponse create(RoleRequest request) {
        String name = request.name().trim().toUpperCase(Locale.ROOT);
        if (roleRepository.existsByName(name)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Role already exists");
        }
        Role role = new Role();
        role.setName(name);
        role.setType(Role.TYPE_CUSTOM);
        role.setLevel(request.level() == null ? Role.LEVEL_CLIENT : request.level());
        role.setDescription(request.description());
        return RoleDetailResponse.from(roleRepository.save(role));
    }

    /** System roles keep their name and level (code depends on them); only the description can change. */
    @Transactional
    public RoleDetailResponse update(Long id, RoleRequest request) {
        Role role = find(id);
        String name = request.name().trim().toUpperCase(Locale.ROOT);
        if (role.isSystemRole()) {
            if (!role.getName().equals(name)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "System roles cannot be renamed");
            }
        } else {
            if (!role.getName().equals(name) && roleRepository.existsByName(name)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Role already exists");
            }
            role.setName(name);
            if (request.level() != null) {
                role.setLevel(request.level());
            }
        }
        role.setDescription(request.description());
        return RoleDetailResponse.from(role);
    }

    @Transactional
    public void delete(Long id) {
        Role role = find(id);
        if (role.isSystemRole()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "System roles cannot be deleted");
        }
        if (userRepository.existsByRolesId(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Role is still assigned to users");
        }
        roleRepository.delete(role);
    }

    @Transactional
    public RoleDetailResponse setPermissions(Long id, Set<Long> permissionIds) {
        Role role = find(id);
        if (RoleNames.SYSTEM_OWNER.equals(role.getName())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "SYSTEM_OWNER always has every permission");
        }
        if (RoleNames.ADMIN.equals(role.getName())) {
            // prevents locking everyone out of role management
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ADMIN always has every permission");
        }
        List<Permission> permissions = permissionRepository.findAllById(permissionIds);
        if (permissions.size() != permissionIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown permission id");
        }
        role.setPermissions(new HashSet<>(permissions));
        return RoleDetailResponse.from(role);
    }

    @Transactional
    public RoleDetailResponse setMenus(Long id, Set<Long> menuIds) {
        Role role = find(id);
        List<SystemModule> menus = systemModuleRepository.findAllById(menuIds);
        if (menus.size() != menuIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown menu id");
        }
        role.setMenus(new HashSet<>(menus));
        return RoleDetailResponse.from(role);
    }

    private Role find(Long id) {
        return roleRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Role not found"));
    }
}
