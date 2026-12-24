package com.elearning.review.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.security.CurrentUser;
import com.elearning.course.entity.Course;
import com.elearning.course.service.CourseService;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.rbac.entity.PermissionNames;
import com.elearning.review.entity.CourseReview;
import com.elearning.review.repository.CourseReviewRepository;
import com.elearning.storage.StorageService;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.*;

/** Course ratings & reviews: only learners with access may review; the course's instructor may reply. */
@Service
@RequiredArgsConstructor
public class ReviewService {
    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final CourseReviewRepository reviewRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final UserRepository userRepository;
    private final CourseService courseService;
    private final StorageService storageService;
    private final com.elearning.notification.service.NotificationService notifications;

    public record ReviewRequest(@Min(1) @Max(5) int rating, @Size(max = 2000) String comment) {
    }

    public record ReplyRequest(@NotBlank @Size(max = 2000) String reply) {
    }

    public record ReviewResponse(Long id, int rating, String comment, Long userId, String userName, String userAvatarUrl,
                                 String reply, LocalDateTime repliedAt, LocalDateTime createdAt, LocalDateTime updatedAt) {
    }

    /** average null when there are no reviews; distribution maps 5..1 to counts. */
    public record ReviewSummary(Double average, long count, Map<Integer, Long> distribution, ReviewResponse mine,
                                boolean canReview) {
    }

    @Transactional(readOnly = true)
    public Page<ReviewResponse> list(Long courseId, Integer rating, Pageable pageable) {
        Page<CourseReview> page = rating == null
                ? reviewRepository.findByCourseIdOrderByCreatedAtDesc(courseId, pageable)
                : reviewRepository.findByCourseIdAndRatingOrderByCreatedAtDesc(courseId, rating, pageable);
        return page.map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public ReviewSummary summary(Long courseId, String emailOrNull) {
        Map<Integer, Long> dist = new LinkedHashMap<>();
        for (int i = 5; i >= 1; i--) dist.put(i, 0L);
        long count = 0, sum = 0;
        for (Object[] r : reviewRepository.distribution(courseId)) {
            int rating = ((Number) r[0]).intValue();
            long n = ((Number) r[1]).longValue();
            dist.put(rating, n);
            count += n;
            sum += rating * n;
        }
        ReviewResponse mine = null;
        boolean canReview = false;
        if (emailOrNull != null) {
            mine = reviewRepository.findByCourseIdAndUserEmail(courseId, emailOrNull).map(this::toResponse).orElse(null);
            canReview = enrollmentRepository.findActiveByUserEmailAndCourseId(emailOrNull, courseId).isPresent();
        }
        Double avg = count == 0 ? null : Math.round(sum * 10.0 / count) / 10.0;
        return new ReviewSummary(avg, count, dist, mine, canReview);
    }

    /** Creates or updates the caller's review. */
    @Transactional
    public ReviewResponse upsert(Long courseId, String email, ReviewRequest r) {
        Course course = courseService.find(courseId);
        User user = userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (enrollmentRepository.findActiveByUserEmailAndCourseId(email, courseId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Enroll in the course to review it");
        }
        CourseReview review = reviewRepository.findByCourseIdAndUserEmail(courseId, email).orElseGet(() -> {
            CourseReview n = new CourseReview();
            n.setCourse(course);
            n.setUser(user);
            return n;
        });
        boolean isNew = review.getId() == null;
        review.setRating(r.rating());
        review.setComment(r.comment() == null || r.comment().isBlank() ? null : r.comment().trim());
        CourseReview saved = reviewRepository.save(review);
        if (isNew) {
            webhooks.publish(com.elearning.integration.webhook.WebhookEvent.ReviewPosted, saved.getId(), null, com.elearning.integration.webhook.WebhookDocuments.review(saved));
            notifications.notify(course.getInstructor(), com.elearning.notification.entity.NotificationType.REVIEW, user.getFullName() + " rated " + course.getTitle() + " " + r.rating() + "★",
                    saved.getComment(), "/courses/" + course.getId());
        }
        return toResponse(saved);
    }

    @Transactional
    public void deleteMine(Long courseId, String email) {
        reviewRepository.findByCourseIdAndUserEmail(courseId, email).ifPresent(reviewRepository::delete);
    }

    /** The course's instructor (or an admin) answers a review. */
    @Transactional
    public ReviewResponse reply(Long reviewId, String email, String text) {
        CourseReview review = find(reviewId);
        courseService.requireManageable(review.getCourse().getId(), email);
        review.setReply(text.trim());
        review.setRepliedAt(LocalDateTime.now());
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.ReviewReplied, review.getId(), null, com.elearning.integration.webhook.WebhookDocuments.review(review));
        notifications.notify(review.getUser(), com.elearning.notification.entity.NotificationType.REVIEW_REPLY, "The instructor replied to your review",
                review.getCourse().getTitle() + ": " + review.getReply(), "/courses/" + review.getCourse().getId());
        return toResponse(review);
    }

    /** Moderation (courses.manage_all). */
    @Transactional
    public void delete(Long reviewId) {
        if (!CurrentUser.hasAuthority(PermissionNames.COURSES_MANAGE_ALL)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not allowed");
        }
        reviewRepository.delete(find(reviewId));
    }

    private CourseReview find(Long id) {
        return reviewRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Review not found"));
    }

    private ReviewResponse toResponse(CourseReview r) {
        User u = r.getUser();
        return new ReviewResponse(r.getId(), r.getRating(), r.getComment(), u.getId(), u.getFullName(),
                storageService.publicUrl(u.getAvatarKey()), r.getReply(), r.getRepliedAt(), r.getCreatedAt(), r.getUpdatedAt());
    }
}
