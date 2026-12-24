package com.elearning.coupon.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.security.CurrentUser;
import com.elearning.coupon.dto.CouponDtos.CouponRequest;
import com.elearning.coupon.dto.CouponDtos.CouponResponse;
import com.elearning.coupon.entity.Coupon;
import com.elearning.coupon.entity.DiscountType;
import com.elearning.coupon.repository.CouponRepository;
import com.elearning.course.entity.Course;
import com.elearning.course.service.CourseService;
import com.elearning.rbac.entity.PermissionNames;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

/**
 * Instructors (coupons.manage_own) manage coupons for their own courses;
 * admins (coupons.manage_all) manage every coupon and can create site-wide ones.
 */
@Service
@RequiredArgsConstructor
public class CouponService {
    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final CouponRepository couponRepository;
    private final UserRepository userRepository;
    private final CourseService courseService;

    @Transactional(readOnly = true)
    public List<CouponResponse> list(String email) {
        List<Coupon> coupons = isAdmin()
                ? couponRepository.findAllByOrderByCreatedAtDesc()
                : couponRepository.findByInstructorIdOrderByCreatedAtDesc(user(email).getId());
        return coupons.stream().map(CouponResponse::from).toList();
    }

    @Transactional
    public CouponResponse create(String email, CouponRequest request) {
        String code = normalize(request.code());
        if (couponRepository.existsByCode(code)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Coupon code already exists");
        }
        User creator = user(email);
        Coupon coupon = new Coupon();
        coupon.setCode(code);
        coupon.setCreatedBy(creator);
        apply(coupon, request, creator);
        CouponResponse out = CouponResponse.from(couponRepository.save(coupon));
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.CouponCreated, out.id(), null, out);
        return out;
    }

    @Transactional
    public CouponResponse update(Long id, String email, CouponRequest request) {
        Coupon coupon = findManaged(id, email);
        String code = normalize(request.code());
        if (!coupon.getCode().equals(code)) {
            if (coupon.getRedemptions() > 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A redeemed coupon's code cannot change");
            }
            if (couponRepository.existsByCode(code)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Coupon code already exists");
            }
            coupon.setCode(code);
        }
        apply(coupon, request, user(email));
        CouponResponse out = CouponResponse.from(coupon);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.CouponUpdated, out.id(), null, out);
        return out;
    }

    @Transactional
    public void delete(Long id, String email) {
        var coupon = findManaged(id, email);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.CouponDeleted, coupon.getId(), null, com.elearning.integration.webhook.WebhookDocuments.deleted(coupon.getId(), coupon.getCode()));
        couponRepository.delete(coupon);
    }

    // ---------- helpers ----------

    private void apply(Coupon coupon, CouponRequest r, User actor) {
        if (r.discountType() == DiscountType.PERCENT && r.discountValue().compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Percent discount cannot exceed 100");
        }
        if (r.startsAt() != null && r.expiresAt() != null && !r.expiresAt().isAfter(r.startsAt())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expiry must be after the start date");
        }
        Course course = r.courseId() == null ? null : courseService.find(r.courseId());
        if (isAdmin()) {
            coupon.setInstructor(null); // admin coupons: one course, or site-wide
        } else {
            if (course != null && !course.getInstructor().getId().equals(actor.getId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only create coupons for your own courses");
            }
            coupon.setInstructor(actor);
        }
        coupon.setCourse(course);
        coupon.setDiscountType(r.discountType());
        coupon.setDiscountValue(r.discountValue());
        coupon.setMaxRedemptions(r.maxRedemptions());
        coupon.setStartsAt(r.startsAt());
        coupon.setExpiresAt(r.expiresAt());
        coupon.setActive(r.active() == null || r.active());
    }

    private Coupon findManaged(Long id, String email) {
        Coupon coupon = couponRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Coupon not found"));
        if (!isAdmin() && (coupon.getInstructor() == null || !coupon.getInstructor().getId().equals(user(email).getId()))) {
            throw new ResourceNotFoundException("Coupon not found");
        }
        return coupon;
    }

    private static boolean isAdmin() {
        return CurrentUser.hasAuthority(PermissionNames.COUPONS_MANAGE_ALL);
    }

    public static String normalize(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private User user(String email) {
        return userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
