package com.elearning.integration.webhook;

import com.elearning.announcement.service.AnnouncementService.AnnouncementResponse;
import com.elearning.assessment.dto.AssessmentDtos.AssessmentSummary;
import com.elearning.category.dto.CategoryResponse;
import com.elearning.certificate.service.CertificateService.CertificateView;
import com.elearning.coupon.dto.CouponDtos.CouponResponse;
import com.elearning.course.dto.CourseResponse;
import com.elearning.curriculum.dto.CurriculumDtos.LessonResponse;
import com.elearning.earnings.dto.EarningsDtos.PayoutResponse;
import com.elearning.integration.webhook.WebhookDocuments.*;
import com.elearning.order.dto.OrderDtos.OrderResponse;
import com.elearning.organization.dto.OrgDtos.MemberResponse;
import com.elearning.organization.dto.OrgDtos.OrgSummary;
import com.elearning.organization.dto.OrgDtos.SubscriptionResponse;
import com.elearning.qa.service.QaService.QuestionSummary;
import com.elearning.reel.service.ReelService.ReelResponse;
import com.elearning.user.dto.UserResponse;

/**
 * Every event the platform publishes. The payload is always the same envelope:
 * {@code {eventType, occurredAt, companyId, documentType, documentId, payloadVersion, document}}
 * where {@code document} is shaped like {@link #documentClass}. companyId is the organisation id when the
 * record belongs to an organisation (seats, subscriptions, company orders), otherwise null.
 */
public enum WebhookEvent {
    // users
    UserRegistered("Users", "USER", "A person creates an account on the sign-up page.", UserResponse.class),
    UserCreated("Users", "USER", "An administrator (or a connector) adds a user.", UserResponse.class),
    UserUpdated("Users", "USER", "A user's profile details are changed by an administrator.", UserResponse.class),
    UserRolesChanged("Users", "USER", "A user's roles are replaced (e.g. made an instructor).", UserResponse.class),
    UserStatusChanged("Users", "USER", "A user is activated or disabled.", UserResponse.class),
    UserDeleted("Users", "USER", "A user account is permanently deleted. Document holds the id and \"name <email>\".", DeletedDocument.class),
    // catalogue
    CategoryCreated("Categories", "CATEGORY", "A course category is created.", CategoryResponse.class),
    CategoryUpdated("Categories", "CATEGORY", "A category's name or description changes.", CategoryResponse.class),
    CategoryDeleted("Categories", "CATEGORY", "A category is deleted. Document holds its id and name.", DeletedDocument.class),
    CourseCreated("Courses", "COURSE", "An instructor creates a course (draft).", CourseResponse.class),
    CourseUpdated("Courses", "COURSE", "Course details (title, price, level, category…) change.", CourseResponse.class),
    CoursePublished("Courses", "COURSE", "A course goes live in the catalogue.", CourseResponse.class),
    CourseUnpublished("Courses", "COURSE", "A course is taken out of the catalogue.", CourseResponse.class),
    CourseDeleted("Courses", "COURSE", "A course is deleted. Document holds its id and title.", DeletedDocument.class),
    LessonCreated("Lessons", "LESSON", "A lesson is added to a course section.", LessonResponse.class),
    LessonUpdated("Lessons", "LESSON", "A lesson's title, type, content or video changes.", LessonResponse.class),
    LessonDeleted("Lessons", "LESSON", "A lesson is removed. Document holds its id and title.", DeletedDocument.class),
    // learning
    EnrollmentCreated("Enrollments", "ENROLLMENT", "A learner gets access to a course (free, purchase, grant, seat or subscription).", EnrollmentDocument.class),
    EnrollmentCompleted("Enrollments", "ENROLLMENT", "A learner completes every lesson of a course.", EnrollmentDocument.class),
    EnrollmentRemoved("Enrollments", "ENROLLMENT", "A learner leaves a free course.", EnrollmentDocument.class),
    LessonCompleted("Enrollments", "LESSON_PROGRESS", "A learner marks a lesson complete. Includes overall course progress.", LessonProgressDocument.class),
    AssessmentPublished("Assessments", "ASSESSMENT", "A quiz or exam is published to learners.", AssessmentSummary.class),
    AttemptSubmitted("Assessments", "ATTEMPT", "A learner submits a quiz or exam. Includes score, percent and pass/fail.", AttemptDocument.class),
    CertificateIssued("Certificates", "CERTIFICATE", "A learner earns a course certificate.", CertificateView.class),
    // commerce
    OrderCreated("Orders", "ORDER", "Checkout started: an order is placed and awaits payment.", OrderResponse.class),
    OrderPaid("Orders", "ORDER", "Payment confirmed (Paynow, test or invoice). Full order with items.", OrderResponse.class),
    OrderFailed("Orders", "ORDER", "Payment failed or was cancelled.", OrderResponse.class),
    OrderRefunded("Orders", "ORDER", "A paid order is refunded and access removed.", OrderResponse.class),
    CouponCreated("Coupons", "COUPON", "A discount coupon is created.", CouponResponse.class),
    CouponUpdated("Coupons", "COUPON", "A coupon is changed or (de)activated.", CouponResponse.class),
    CouponDeleted("Coupons", "COUPON", "A coupon is deleted.", DeletedDocument.class),
    PayoutCreated("Payouts", "PAYOUT", "An instructor is paid out their available earnings.", PayoutResponse.class),
    // organisations
    OrganizationCreated("Organisations", "ORGANIZATION", "A company or institution account is created.", OrgSummary.class),
    OrganizationUpdated("Organisations", "ORGANIZATION", "Organisation name, type or contact email changes.", OrgSummary.class),
    MemberInvited("Organisations", "ORG_MEMBER", "Someone is invited to an organisation.", MemberResponse.class),
    MemberJoined("Organisations", "ORG_MEMBER", "An invitation is accepted.", MemberResponse.class),
    MemberRemoved("Organisations", "ORG_MEMBER", "A member is removed or an invitation cancelled.", MemberResponse.class),
    SubscriptionActivated("Organisations", "SUBSCRIPTION", "An organisation's catalogue subscription starts (after payment).", SubscriptionResponse.class),
    SeatAssigned("Organisations", "SEAT", "A course seat is assigned to a member.", SeatDocument.class),
    SeatRevoked("Organisations", "SEAT", "A course seat is taken back from a member.", SeatDocument.class),
    // community
    ReviewPosted("Community", "REVIEW", "A learner rates and reviews a course (first time).", ReviewDocument.class),
    ReviewReplied("Community", "REVIEW", "The instructor replies to a review.", ReviewDocument.class),
    AnnouncementPosted("Community", "ANNOUNCEMENT", "An instructor posts an announcement to a course.", AnnouncementResponse.class),
    QuestionAsked("Community", "QUESTION", "A learner asks a question in a course's Q&A.", QuestionSummary.class),
    QuestionAnswered("Community", "ANSWER", "Someone answers a Q&A question.", AnswerDocument.class),
    ReelPosted("Community", "REEL", "A short learning video (reel) is posted.", ReelResponse.class),
    // assignments
    AssignmentPublished("Assignments", "ASSIGNMENT", "A teacher publishes an assignment to a course.", com.elearning.assignment.AssignmentService.AssignmentView.class),
    AssignmentSubmitted("Assignments", "SUBMISSION", "A learner hands in (or re-submits) an assignment.", com.elearning.assignment.AssignmentService.SubmissionView.class),
    AssignmentGraded("Assignments", "SUBMISSION", "A teacher marks a submission. Includes points and feedback.", com.elearning.assignment.AssignmentService.SubmissionView.class),
    // system
    Ping("System", "PING", "Test event sent from the \"Send test\" button. Never fired by real activity.", PingDocument.class);

    public static final String ALL = "*";

    private final String group;
    private final String documentType;
    private final String description;
    private final Class<?> documentClass;

    WebhookEvent(String group, String documentType, String description, Class<?> documentClass) {
        this.group = group;
        this.documentType = documentType;
        this.description = description;
        this.documentClass = documentClass;
    }

    public String group() { return group; }
    public String documentType() { return documentType; }
    public String description() { return description; }
    public Class<?> documentClass() { return documentClass; }

    public static WebhookEvent parse(String name) {
        for (WebhookEvent e : values()) if (e.name().equals(name)) return e;
        throw new IllegalArgumentException("Unknown event: " + name);
    }

    public static boolean isValidSubscription(String name) {
        if (ALL.equals(name)) return true;
        for (WebhookEvent e : values()) if (e.name().equals(name)) return true;
        return false;
    }
}
