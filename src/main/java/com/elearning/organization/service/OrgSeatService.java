package com.elearning.organization.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.course.entity.Course;
import com.elearning.enrollment.entity.EnrollmentSource;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.enrollment.service.AccessGranter;
import com.elearning.organization.dto.OrgDtos.Assignee;
import com.elearning.organization.dto.OrgDtos.LicenseResponse;
import com.elearning.organization.entity.*;
import com.elearning.organization.repository.OrgMemberRepository;
import com.elearning.organization.repository.SeatAssignmentRepository;
import com.elearning.organization.repository.SeatLicenseRepository;
import com.elearning.storage.StorageService;
import com.elearning.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

/** Course seats owned by an organisation and who they are assigned to. */
@Service
@RequiredArgsConstructor
public class OrgSeatService {
    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final SeatLicenseRepository licenseRepository;
    private final SeatAssignmentRepository assignmentRepository;
    private final OrgMemberRepository memberRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final AccessGranter granter;
    private final StorageService storageService;
    private final OrgGuard guard;

    @Transactional(readOnly = true)
    public List<LicenseResponse> licenses(Long orgId, String email) {
        guard.requireMember(orgId, email);
        return licenseRepository.findByOrganizationIdOrderByCreatedAtAsc(orgId).stream().map(this::toResponse).toList();
    }

    /** Fulfilment of a paid seat order. */
    @Transactional
    public void addSeats(Organization org, Course course, int quantity) {
        SeatLicense license = licenseRepository.findByOrganizationIdAndCourseId(org.getId(), course.getId())
                .orElseGet(() -> {
                    SeatLicense l = new SeatLicense();
                    l.setOrganization(org);
                    l.setCourse(course);
                    return l;
                });
        license.setSeatsTotal(license.getSeatsTotal() + quantity);
        licenseRepository.save(license);
    }

    /** Refund of a seat order: the refunded seats must not be in use. */
    @Transactional
    public void removeSeats(Organization org, Course course, int quantity) {
        licenseRepository.findByOrganizationIdAndCourseId(org.getId(), course.getId()).ifPresent(l -> {
            long used = assignmentRepository.countByLicenseId(l.getId());
            if (l.getSeatsTotal() - quantity < used) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Unassign " + (used - (l.getSeatsTotal() - quantity)) + " seat(s) of '" + course.getTitle() + "' first");
            }
            l.setSeatsTotal(l.getSeatsTotal() - quantity);
            if (l.getSeatsTotal() == 0) licenseRepository.delete(l);
        });
    }

    @Transactional
    public LicenseResponse assign(Long orgId, Long licenseId, Long memberId, String email) {
        Organization org = guard.requireAdmin(orgId, email);
        SeatLicense license = license(orgId, licenseId);
        OrgMember member = memberRepository.findById(memberId)
                .filter(m -> m.getOrganization().getId().equals(orgId))
                .orElseThrow(() -> new ResourceNotFoundException("Member not found"));
        if (member.getStatus() != MemberStatus.ACTIVE || member.getUser() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, member.getEmail() + " hasn't accepted the invitation yet");
        }
        User user = member.getUser();
        if (assignmentRepository.findByLicenseIdAndUserId(licenseId, user.getId()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Seat already assigned to " + member.getEmail());
        }
        if (assignmentRepository.countByLicenseId(licenseId) >= license.getSeatsTotal()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No free seats left for this course");
        }
        granter.grant(user, license.getCourse(), EnrollmentSource.ORGANIZATION, BigDecimal.ZERO, org, null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, member.getEmail() + " already has access to this course"));
        SeatAssignment a = new SeatAssignment();
        a.setLicense(license);
        a.setUser(user);
        assignmentRepository.save(a);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.SeatAssigned, licenseId, orgId, new com.elearning.integration.webhook.WebhookDocuments.SeatDocument(orgId, org.getName(), licenseId,
                license.getCourse().getId(), license.getCourse().getTitle(), user.getId(), user.getFullName(), user.getEmail(),
                java.time.LocalDateTime.now()));
        return toResponse(license);
    }

    /** Frees the seat; the member loses access to the course. */
    @Transactional
    public LicenseResponse unassign(Long orgId, Long licenseId, Long userId, String email) {
        guard.requireAdmin(orgId, email);
        SeatLicense license = license(orgId, licenseId);
        SeatAssignment a = assignmentRepository.findByLicenseIdAndUserId(licenseId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Seat assignment not found"));
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.SeatRevoked, licenseId, orgId, new com.elearning.integration.webhook.WebhookDocuments.SeatDocument(orgId, license.getOrganization().getName(), licenseId,
                license.getCourse().getId(), license.getCourse().getTitle(), a.getUser().getId(), a.getUser().getFullName(),
                a.getUser().getEmail(), java.time.LocalDateTime.now()));
        assignmentRepository.delete(a);
        enrollmentRepository.findByUserIdAndCourseId(userId, license.getCourse().getId())
                .filter(e -> e.getSource() == EnrollmentSource.ORGANIZATION && e.getOrganization() != null
                        && e.getOrganization().getId().equals(orgId))
                .ifPresent(enrollmentRepository::delete);
        return toResponse(license);
    }

    /** A member leaves or is removed: free their seats and end all access the organisation gave them. */
    @Transactional
    public void revokeAll(Long orgId, Long userId) {
        assignmentRepository.deleteAll(assignmentRepository.findByOrganizationAndUser(orgId, userId));
        enrollmentRepository.deleteOrganizationEnrollments(orgId, userId);
    }

    public long[] totals(Long orgId) {
        long total = 0, used = 0;
        for (SeatLicense l : licenseRepository.findByOrganizationIdOrderByCreatedAtAsc(orgId)) {
            total += l.getSeatsTotal();
            used += assignmentRepository.countByLicenseId(l.getId());
        }
        return new long[]{total, used};
    }

    private SeatLicense license(Long orgId, Long licenseId) {
        return licenseRepository.findById(licenseId)
                .filter(l -> l.getOrganization().getId().equals(orgId))
                .orElseThrow(() -> new ResourceNotFoundException("Seat license not found"));
    }

    private LicenseResponse toResponse(SeatLicense l) {
        List<Assignee> assignees = assignmentRepository.findByLicenseId(l.getId()).stream()
                .map(a -> new Assignee(a.getUser().getId(), a.getUser().getFullName(), a.getUser().getEmail(), a.getCreatedAt()))
                .toList();
        return new LicenseResponse(l.getId(), l.getCourse().getId(), l.getCourse().getTitle(),
                storageService.publicUrl(l.getCourse().getThumbnailKey()), l.getSeatsTotal(), assignees.size(), assignees);
    }
}
