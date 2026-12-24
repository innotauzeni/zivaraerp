package com.elearning.organization.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.util.SlugUtils;
import com.elearning.enrollment.dto.EnrollmentDtos.Progress;
import com.elearning.enrollment.entity.Enrollment;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.enrollment.service.EnrollmentService;
import com.elearning.organization.dto.OrgDtos.*;
import com.elearning.organization.entity.*;
import com.elearning.organization.repository.OrgMemberRepository;
import com.elearning.organization.repository.OrganizationRepository;
import com.elearning.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Organisations, their members and invitations, and the members' learning progress. */
@Service
@RequiredArgsConstructor
public class OrganizationService {
    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final OrganizationRepository organizationRepository;
    private final OrgMemberRepository memberRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final EnrollmentService enrollmentService;
    private final OrgSeatService seatService;
    private final OrgSubscriptionService subscriptionService;
    private final OrgGuard guard;
    private final com.elearning.notification.service.NotificationService notifications;
    private final com.elearning.user.repository.UserRepository userRepository;

    // ---------- organisations ----------

    /** Anyone can register an organisation; the creator becomes its first admin. */
    @Transactional
    public OrgDetail create(String email, OrgRequest r) {
        User creator = guard.user(email);
        Organization org = new Organization();
        org.setName(r.name().trim());
        org.setType(r.type());
        org.setContactEmail(r.contactEmail().trim().toLowerCase(Locale.ROOT));
        org.setCreatedBy(creator);
        org.setSlug(SlugUtils.unique(r.name(), 170, organizationRepository::existsBySlug));
        organizationRepository.save(org);

        OrgMember admin = new OrgMember();
        admin.setOrganization(org);
        admin.setUser(creator);
        admin.setEmail(creator.getEmail());
        admin.setRole(OrgRole.ADMIN);
        admin.setStatus(MemberStatus.ACTIVE);
        admin.setJoinedAt(LocalDateTime.now());
        memberRepository.save(admin);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.OrganizationCreated, org.getId(), org.getId(), summary(org, null));
        return detail(org, OrgRole.ADMIN);
    }

    @Transactional
    public OrgDetail update(Long orgId, String email, OrgRequest r) {
        Organization org = guard.requireAdmin(orgId, email);
        org.setName(r.name().trim());
        org.setType(r.type());
        org.setContactEmail(r.contactEmail().trim().toLowerCase(Locale.ROOT));
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.OrganizationUpdated, org.getId(), org.getId(), summary(org, null));
        return detail(org, myRole(orgId, email));
    }

    @Transactional(readOnly = true)
    public List<OrgSummary> mine(String email) {
        return memberRepository.findByUserIdAndStatus(guard.user(email).getId(), MemberStatus.ACTIVE).stream()
                .map(m -> summary(m.getOrganization(), m.getRole()))
                .toList();
    }

    /** Platform admin view. */
    @Transactional(readOnly = true)
    public List<OrgSummary> all() {
        return organizationRepository.findAllByOrderByNameAsc().stream().map(o -> summary(o, null)).toList();
    }

    @Transactional(readOnly = true)
    public OrgDetail detail(Long orgId, String email) {
        return detail(guard.requireMember(orgId, email), myRole(orgId, email));
    }

    // ---------- members ----------

    @Transactional(readOnly = true)
    public List<MemberResponse> members(Long orgId, String email) {
        guard.requireAdmin(orgId, email);
        return memberRepository.findByOrganizationIdOrderByEmailAsc(orgId).stream().map(this::toMember).toList();
    }

    /** Invites people by email; they accept from their account (existing members are skipped). */
    @Transactional
    public List<MemberResponse> invite(Long orgId, String email, InviteRequest r) {
        Organization org = guard.requireAdmin(orgId, email);
        for (String raw : r.emails()) {
            String address = raw.trim().toLowerCase(Locale.ROOT);
            if (address.isEmpty() || memberRepository.findByOrganizationIdAndEmail(orgId, address).isPresent()) continue;
            OrgMember m = new OrgMember();
            m.setOrganization(org);
            m.setEmail(address);
            m.setRole(r.role() == null ? OrgRole.MEMBER : r.role());
            m.setStatus(MemberStatus.INVITED);
            memberRepository.save(m);
            webhooks.publish(com.elearning.integration.webhook.WebhookEvent.MemberInvited, m.getId(), orgId, toMember(m));
            userRepository.findByEmail(address).ifPresent(u -> notifications.notify(u, com.elearning.notification.entity.NotificationType.INVITATION,
                    "Invitation to join " + org.getName(), "Accept it from your organisations page.", "/organizations"));
        }
        return members(orgId, email);
    }

    /** Used by integration connectors (no signed-in org admin). @return true if a new invitation was created */
    @Transactional
    public boolean inviteAsSystem(Long orgId, String rawEmail, OrgRole role) {
        Organization org = organizationRepository.findById(orgId)
                .orElseThrow(() -> new com.elearning.common.exception.ResourceNotFoundException("Organisation not found"));
        String address = rawEmail.trim().toLowerCase(Locale.ROOT);
        if (address.isEmpty() || memberRepository.findByOrganizationIdAndEmail(orgId, address).isPresent()) return false;
        OrgMember m = new OrgMember();
        m.setOrganization(org);
        m.setEmail(address);
        m.setRole(role == null ? OrgRole.MEMBER : role);
        m.setStatus(MemberStatus.INVITED);
        memberRepository.save(m);
        userRepository.findByEmail(address).ifPresent(u -> notifications.notify(u, com.elearning.notification.entity.NotificationType.INVITATION,
                "Invitation to join " + org.getName(), "Accept it from your organisations page.", "/organizations"));
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.MemberInvited, m.getId(), orgId, toMember(m));
        return true;
    }

    @Transactional
    public MemberResponse changeRole(Long orgId, Long memberId, OrgRole role, String email) {
        guard.requireAdmin(orgId, email);
        OrgMember m = member(orgId, memberId);
        if (m.getRole() == OrgRole.ADMIN && role != OrgRole.ADMIN) requireAnotherAdmin(orgId);
        m.setRole(role);
        return toMember(m);
    }

    /** Removes a member (or cancels an invitation); their seats are freed and organisation access ends. */
    @Transactional
    public void remove(Long orgId, Long memberId, String email) {
        guard.requireAdmin(orgId, email);
        OrgMember m = member(orgId, memberId);
        if (m.getRole() == OrgRole.ADMIN && m.getStatus() == MemberStatus.ACTIVE) requireAnotherAdmin(orgId);
        if (m.getUser() != null) seatService.revokeAll(orgId, m.getUser().getId());
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.MemberRemoved, m.getId(), orgId, toMember(m));
        memberRepository.delete(m);
    }

    // ---------- invitations (the invited person) ----------

    @Transactional(readOnly = true)
    public List<InvitationResponse> invitations(String email) {
        return memberRepository.findByEmailAndStatus(email.toLowerCase(Locale.ROOT), MemberStatus.INVITED).stream()
                .map(m -> new InvitationResponse(m.getId(), m.getOrganization().getId(), m.getOrganization().getName(),
                        m.getOrganization().getType(), m.getRole(), m.getInvitedAt()))
                .toList();
    }

    @Transactional
    public OrgSummary accept(Long memberId, String email) {
        OrgMember m = invitation(memberId, email);
        m.setUser(guard.user(email));
        m.setStatus(MemberStatus.ACTIVE);
        m.setJoinedAt(LocalDateTime.now());
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.MemberJoined, m.getId(), m.getOrganization().getId(), toMember(m));
        return summary(m.getOrganization(), m.getRole());
    }

    @Transactional
    public void decline(Long memberId, String email) {
        memberRepository.delete(invitation(memberId, email));
    }

    // ---------- reporting ----------

    /** Every seat/subscription enrollment of the organisation's people with progress. */
    @Transactional(readOnly = true)
    public ProgressPage progress(Long orgId, String email, String q, Long courseId, Boolean completed,
                                 org.springframework.data.domain.Pageable pageable) {
        guard.requireAdmin(orgId, email);
        org.springframework.data.domain.Page<Enrollment> page = enrollmentRepository.pageByOrganization(
                orgId, com.elearning.common.util.Paging.like(q), courseId, completed, pageable);
        Map<Long, Progress> progress = enrollmentService.progressFor(page.getContent());
        Object[] totals = enrollmentRepository.organizationTotals(orgId).stream().findFirst().orElse(new Object[]{0L, 0L});
        long total = totals[0] == null ? 0 : ((Number) totals[0]).longValue();
        long done = totals[1] == null ? 0 : ((Number) totals[1]).longValue();
        return new ProgressPage(page.map(e -> new ProgressRow(e.getUser().getId(), e.getUser().getFullName(), e.getUser().getEmail(),
                        e.getCourse().getId(), e.getCourse().getTitle(), e.getSource(), e.getCreatedAt(),
                        e.getLastAccessedAt(), e.getCompletedAt(), progress.get(e.getId()))), total, done);
    }

    /** A page of rows plus organisation-wide totals (independent of the filters). */
    public record ProgressPage(org.springframework.data.domain.Page<ProgressRow> rows, long totalEnrollments,
                               long completedEnrollments) {
    }

    // ---------- helpers ----------

    private OrgDetail detail(Organization org, OrgRole myRole) {
        long[] seats = seatService.totals(org.getId());
        SubscriptionResponse active = subscriptionService.forOrganization(org.getId()).stream()
                .filter(SubscriptionResponse::active).findFirst().orElse(null);
        return new OrgDetail(summary(org, myRole),
                memberRepository.countByOrganizationIdAndStatus(org.getId(), MemberStatus.INVITED),
                seats[0], seats[1], active);
    }

    private OrgSummary summary(Organization o, OrgRole myRole) {
        return new OrgSummary(o.getId(), o.getName(), o.getSlug(), o.getType(), o.getContactEmail(), myRole,
                memberRepository.countByOrganizationIdAndStatus(o.getId(), MemberStatus.ACTIVE), o.getCreatedAt());
    }

    private MemberResponse toMember(OrgMember m) {
        return new MemberResponse(m.getId(), m.getUser() == null ? null : m.getUser().getId(), m.getEmail(),
                m.getUser() == null ? null : m.getUser().getFullName(), m.getRole(), m.getStatus(),
                m.getInvitedAt(), m.getJoinedAt());
    }

    private OrgRole myRole(Long orgId, String email) {
        return guard.membership(orgId, email).map(OrgMember::getRole).orElse(null);
    }

    private OrgMember member(Long orgId, Long memberId) {
        return memberRepository.findById(memberId)
                .filter(m -> m.getOrganization().getId().equals(orgId))
                .orElseThrow(() -> new ResourceNotFoundException("Member not found"));
    }

    private OrgMember invitation(Long memberId, String email) {
        return memberRepository.findById(memberId)
                .filter(m -> m.getStatus() == MemberStatus.INVITED && m.getEmail().equalsIgnoreCase(email))
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));
    }

    private void requireAnotherAdmin(Long orgId) {
        if (memberRepository.countByOrganizationIdAndRoleAndStatus(orgId, OrgRole.ADMIN, MemberStatus.ACTIVE) <= 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An organisation needs at least one admin");
        }
    }
}
