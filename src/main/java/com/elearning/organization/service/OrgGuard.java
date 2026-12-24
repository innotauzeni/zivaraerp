package com.elearning.organization.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.security.CurrentUser;
import com.elearning.organization.entity.MemberStatus;
import com.elearning.organization.entity.OrgMember;
import com.elearning.organization.entity.OrgRole;
import com.elearning.organization.entity.Organization;
import com.elearning.organization.repository.OrgMemberRepository;
import com.elearning.organization.repository.OrganizationRepository;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

/** Organisation-level access checks. Platform admins (organizations.manage) can act on every organisation. */
@Component
@RequiredArgsConstructor
public class OrgGuard {
    public static final String PLATFORM_PERMISSION = "organizations.manage";

    private final OrganizationRepository organizationRepository;
    private final OrgMemberRepository memberRepository;
    private final UserRepository userRepository;

    public Optional<OrgMember> membership(Long orgId, String email) {
        return userRepository.findByEmail(email)
                .flatMap(u -> memberRepository.findByOrganizationIdAndUserIdAndStatus(orgId, u.getId(), MemberStatus.ACTIVE));
    }

    /** Any active member (or platform admin). */
    public Organization requireMember(Long orgId, String email) {
        Organization org = find(orgId);
        if (!isPlatformAdmin() && membership(orgId, email).isEmpty()) {
            throw new ResourceNotFoundException("Organisation not found");
        }
        return org;
    }

    /** An organisation ADMIN (or platform admin). */
    public Organization requireAdmin(Long orgId, String email) {
        Organization org = find(orgId);
        if (isPlatformAdmin()) return org;
        OrgMember m = membership(orgId, email).orElseThrow(() -> new ResourceNotFoundException("Organisation not found"));
        if (m.getRole() != OrgRole.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only organisation admins can do this");
        }
        return org;
    }

    public boolean isPlatformAdmin() {
        return CurrentUser.hasAuthority(PLATFORM_PERMISSION);
    }

    public User user(String email) {
        return userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    public Organization find(Long orgId) {
        return organizationRepository.findById(orgId).orElseThrow(() -> new ResourceNotFoundException("Organisation not found"));
    }
}
