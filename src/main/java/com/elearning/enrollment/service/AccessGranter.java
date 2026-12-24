package com.elearning.enrollment.service;

import com.elearning.course.entity.Course;
import com.elearning.enrollment.entity.Enrollment;
import com.elearning.enrollment.entity.EnrollmentSource;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.organization.entity.OrgSubscription;
import com.elearning.organization.entity.Organization;
import com.elearning.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * The single place that gives a user access to a course (free enrol, purchase, admin grant, organisation seat,
 * subscription). An enrollment left over from an ended subscription is reused, so progress is kept.
 */
@Component
@RequiredArgsConstructor
public class AccessGranter {
    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final EnrollmentRepository enrollmentRepository;
    private final com.elearning.notification.service.NotificationService notifications;

    /** @return the enrollment, or empty if the user already has active access to the course */
    public Optional<Enrollment> grant(User user, Course course, EnrollmentSource source, BigDecimal pricePaid,
                                      Organization organization, OrgSubscription subscription) {
        if (enrollmentRepository.hasActiveAccess(user.getId(), course.getId())) {
            return Optional.empty();
        }
        Enrollment e = enrollmentRepository.findByUserIdAndCourseId(user.getId(), course.getId())
                .orElseGet(() -> {
                    Enrollment n = new Enrollment();
                    n.setUser(user);
                    n.setCourse(course);
                    return n;
                });
        e.setSource(source);
        e.setPricePaid(pricePaid == null ? BigDecimal.ZERO : pricePaid);
        e.setOrganization(organization);
        e.setSubscription(subscription);
        Enrollment saved = enrollmentRepository.save(e);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.EnrollmentCreated, saved.getId(), organization == null ? null : organization.getId(),
                com.elearning.integration.webhook.WebhookDocuments.enrollment(saved, 0));
        User instructor = course.getInstructor();
        if (instructor != null && !instructor.getId().equals(user.getId())) {
            notifications.notify(instructor, com.elearning.notification.entity.NotificationType.ENROLLMENT, "New student in " + course.getTitle(),
                    user.getFullName() + " enrolled (" + source.name().toLowerCase() + ").", "/instructor/courses/" + course.getId());
        }
        if (source == EnrollmentSource.PURCHASE || source == EnrollmentSource.GRANT || source == EnrollmentSource.ORGANIZATION) {
            notifications.notify(user, com.elearning.notification.entity.NotificationType.ENROLLMENT, "You can now access " + course.getTitle(),
                    source == EnrollmentSource.ORGANIZATION ? "Your organisation assigned you a seat." : "Start learning whenever you are ready.",
                    "/learn/" + course.getId());
        }
        return Optional.of(saved);
    }
}
