package com.elearning.organization.repository;

import com.elearning.organization.entity.MemberStatus;
import com.elearning.organization.entity.OrgMember;
import com.elearning.organization.entity.OrgRole;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OrgMemberRepository extends JpaRepository<OrgMember, Long> {

    @EntityGraph(attributePaths = "user")
    List<OrgMember> findByOrganizationIdOrderByEmailAsc(Long organizationId);

    Optional<OrgMember> findByOrganizationIdAndEmail(Long organizationId, String email);

    Optional<OrgMember> findByOrganizationIdAndUserIdAndStatus(Long organizationId, Long userId, MemberStatus status);

    /** Organisations the user belongs to. */
    @EntityGraph(attributePaths = "organization")
    List<OrgMember> findByUserIdAndStatus(Long userId, MemberStatus status);

    /** Pending invitations for an email address. */
    @EntityGraph(attributePaths = "organization")
    List<OrgMember> findByEmailAndStatus(String email, MemberStatus status);

    long countByOrganizationIdAndStatus(Long organizationId, MemberStatus status);

    long countByOrganizationIdAndRoleAndStatus(Long organizationId, OrgRole role, MemberStatus status);
}
