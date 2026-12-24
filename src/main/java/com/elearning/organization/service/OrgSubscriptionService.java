package com.elearning.organization.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.course.entity.Course;
import com.elearning.earnings.entity.EarningStatus;
import com.elearning.earnings.entity.EarningType;
import com.elearning.earnings.entity.InstructorEarning;
import com.elearning.earnings.repository.InstructorEarningRepository;
import com.elearning.earnings.service.EarningsService;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.order.entity.CourseOrder;
import com.elearning.order.entity.OrderItem;
import com.elearning.order.entity.OrderStatus;
import com.elearning.order.repository.OrderRepository;
import com.elearning.organization.dto.OrgDtos.DistributionLine;
import com.elearning.organization.dto.OrgDtos.SubscriptionResponse;
import com.elearning.organization.entity.OrgSubscription;
import com.elearning.organization.entity.SubscriptionStatus;
import com.elearning.organization.repository.OrgSubscriptionRepository;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;

/** Organisation catalog subscriptions: access, seats, activation and the instructor revenue share. */
@Service
@RequiredArgsConstructor
public class OrgSubscriptionService {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final OrgSubscriptionRepository subscriptionRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final InstructorEarningRepository earningRepository;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final EarningsService earningsService;

    /** An active subscription of one of the user's organisations that includes the course. */
    @Transactional(readOnly = true)
    public Optional<OrgSubscription> covering(Long userId, Course course) {
        Long categoryId = course.getCategory().getId();
        return subscriptionRepository.findActiveForUser(userId, LocalDateTime.now()).stream()
                .filter(s -> s.getCategory() == null || s.getCategory().getId().equals(categoryId))
                .findFirst();
    }

    /** A member who hasn't used the subscription yet takes one of its seats. */
    public void requireSeat(OrgSubscription s, Long userId) {
        if (!enrollmentRepository.usesSubscription(s.getId(), userId)
                && enrollmentRepository.countSubscriptionUsers(s.getId()) >= s.getSeats()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "All " + s.getSeats() + " seats of " + s.getOrganization().getName() + "'s plan are in use");
        }
    }

    /** Called when the subscription order is paid. Renewals start when the current period ends. */
    @Transactional
    public void activate(OrgSubscription s) {
        if (s.getStatus() != SubscriptionStatus.PENDING) return;
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime latest = subscriptionRepository.latestEnd(s.getOrganization().getId(), SubscriptionStatus.ACTIVE);
        LocalDateTime start = latest != null && latest.isAfter(now) ? latest : now;
        s.setStartsAt(start);
        s.setEndsAt(start.plusMonths(s.getPeriod().months()));
        s.setStatus(SubscriptionStatus.ACTIVE);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.SubscriptionActivated, s.getId(), s.getOrganization().getId(), toResponse(s));
    }

    /** Refund: allowed until the revenue has been shared with instructors. */
    @Transactional
    public void cancel(OrgSubscription s) {
        if (s.getDistributedAt() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Revenue of this subscription was already paid to instructors");
        }
        s.setStatus(SubscriptionStatus.CANCELLED);
    }

    @Transactional(readOnly = true)
    public List<SubscriptionResponse> forOrganization(Long orgId) {
        return subscriptionRepository.findByOrganizationIdOrderByCreatedAtDesc(orgId).stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<SubscriptionResponse> allActive() {
        return subscriptionRepository.findByStatusOrderByEndsAtDesc(SubscriptionStatus.ACTIVE).stream().map(this::toResponse).toList();
    }

    public SubscriptionResponse toResponse(OrgSubscription s) {
        return new SubscriptionResponse(s.getId(),
                s.getCategory() == null ? null : s.getCategory().getId(),
                s.getCategory() == null ? null : s.getCategory().getName(),
                s.getSeats(), enrollmentRepository.countSubscriptionUsers(s.getId()), s.getPeriod(), s.getAmount(),
                s.getStatus(), s.getStartsAt(), s.getEndsAt(), s.isActiveAt(LocalDateTime.now()), s.getDistributedAt(),
                s.getOrganization().getName());
    }

    /**
     * Shares the instructor part of a paid subscription (instructor-share %) between instructors, weighted by
     * the lesson time members completed in their courses (or by enrollments when nothing was completed yet).
     * Runs once per subscription.
     */
    @Transactional
    public List<DistributionLine> distribute(Long subscriptionId) {
        OrgSubscription s = subscriptionRepository.findById(subscriptionId)
                .orElseThrow(() -> new ResourceNotFoundException("Subscription not found"));
        if (s.getStatus() != SubscriptionStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only paid subscriptions can be distributed");
        }
        if (s.getDistributedAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Already distributed");
        }
        CourseOrder order = orderRepository.findFirstBySubscriptionIdAndStatus(s.getId(), OrderStatus.PAID)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "No paid order for this subscription"));
        OrderItem item = order.getItems().get(0);

        Map<Long, Long> weights = toMap(enrollmentRepository.completedSecondsByInstructor(s.getId()));
        if (weights.values().stream().mapToLong(Long::longValue).sum() == 0) {
            weights = toMap(enrollmentRepository.enrollmentsByInstructor(s.getId()));
        }
        long total = weights.values().stream().mapToLong(Long::longValue).sum();
        if (total == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Members haven't used any courses yet");
        }

        int share = earningsService.sharePercent();
        List<DistributionLine> lines = new ArrayList<>();
        BigDecimal remaining = s.getAmount();
        List<Map.Entry<Long, Long>> entries = new ArrayList<>(weights.entrySet());
        for (int i = 0; i < entries.size(); i++) {
            Map.Entry<Long, Long> en = entries.get(i);
            BigDecimal gross = i == entries.size() - 1 ? remaining
                    : s.getAmount().multiply(BigDecimal.valueOf(en.getValue())).divide(BigDecimal.valueOf(total), 2, RoundingMode.DOWN);
            remaining = remaining.subtract(gross);
            BigDecimal fee = gross.multiply(BigDecimal.valueOf(100L - share)).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            User instructor = userRepository.getReferenceById(en.getKey());
            InstructorEarning e = new InstructorEarning();
            e.setInstructor(instructor);
            e.setOrderItem(item);
            e.setCourse(null);
            e.setCourseTitle("Subscription · " + s.getOrganization().getName());
            e.setType(EarningType.SUBSCRIPTION_SHARE);
            e.setGross(gross);
            e.setPlatformFee(fee);
            e.setNet(gross.subtract(fee));
            e.setStatus(EarningStatus.AVAILABLE);
            earningRepository.save(e);
            lines.add(new DistributionLine(en.getKey(), instructor.getFullName(), gross, e.getNet()));
        }
        s.setDistributedAt(LocalDateTime.now());
        return lines;
    }

    private static Map<Long, Long> toMap(List<Object[]> rows) {
        Map<Long, Long> m = new LinkedHashMap<>();
        rows.forEach(r -> m.put((Long) r[0], ((Number) r[1]).longValue()));
        return m;
    }
}
