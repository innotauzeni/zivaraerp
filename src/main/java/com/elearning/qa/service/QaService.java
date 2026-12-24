package com.elearning.qa.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.security.CurrentUser;
import com.elearning.common.util.Paging;
import com.elearning.course.entity.Course;
import com.elearning.course.service.CourseService;
import com.elearning.curriculum.entity.Lesson;
import com.elearning.curriculum.repository.LessonRepository;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.notification.entity.NotificationType;
import com.elearning.notification.service.NotificationService;
import com.elearning.qa.entity.LessonAnswer;
import com.elearning.qa.entity.LessonQuestion;
import com.elearning.qa.repository.LessonAnswerRepository;
import com.elearning.qa.repository.LessonQuestionRepository;
import com.elearning.rbac.entity.PermissionNames;
import com.elearning.storage.StorageService;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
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
import java.util.List;

/**
 * Course Q&A. Learners with access (and the course's managers) can read, ask and answer;
 * answers from the instructor/admin are flagged so learners can spot them.
 */
@Service
@RequiredArgsConstructor
public class QaService {
    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final LessonQuestionRepository questions;
    private final LessonAnswerRepository answers;
    private final LessonRepository lessonRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final CourseService courseService;
    private final UserRepository userRepository;
    private final NotificationService notifications;
    private final StorageService storageService;

    public record AskRequest(Long lessonId, @NotBlank @Size(max = 200) String title, @Size(max = 4000) String body) {
    }

    public record AnswerRequest(@NotBlank @Size(max = 4000) String body) {
    }

    public record ResolveRequest(boolean resolved) {
    }

    public record QuestionSummary(Long id, Long courseId, String courseTitle, Long lessonId, String lessonTitle, String title,
                                  String body, Long userId, String userName, String userAvatarUrl, int answerCount,
                                  boolean instructorAnswered, boolean resolved, LocalDateTime createdAt) {
    }

    public record AnswerView(Long id, String body, Long userId, String userName, String userAvatarUrl, boolean byInstructor,
                             LocalDateTime createdAt) {
    }

    public record QuestionDetail(QuestionSummary question, List<AnswerView> answers, boolean canModerate) {
    }

    public record InboxCount(long awaiting) {
    }

    // ---------- reading ----------

    /** filter: all | unanswered | mine */
    @Transactional(readOnly = true)
    public Page<QuestionSummary> list(Long courseId, String email, Long lessonId, String q, String filter, Pageable pageable) {
        User me = user(email);
        requireParticipant(courseService.find(courseId), me);
        boolean unanswered = "unanswered".equalsIgnoreCase(filter);
        Long onlyUser = "mine".equalsIgnoreCase(filter) ? me.getId() : null;
        return questions.search(courseId, lessonId, Paging.like(q), unanswered, onlyUser, pageable).map(this::summary);
    }

    @Transactional(readOnly = true)
    public QuestionDetail get(Long id, String email) {
        LessonQuestion question = find(id);
        User me = user(email);
        boolean manager = requireParticipant(question.getCourse(), me);
        List<AnswerView> list = answers.findByQuestionIdOrderByByInstructorDescCreatedAtAsc(id).stream().map(this::answer).toList();
        return new QuestionDetail(summary(question), list, manager || question.getUser().getId().equals(me.getId()));
    }

    /** The instructor's inbox across their courses (admins see every course). */
    @Transactional(readOnly = true)
    public Page<QuestionSummary> inbox(String email, Long courseId, boolean unanswered, String q, Pageable pageable) {
        return questions.inbox(scope(email), courseId, unanswered, Paging.like(q), pageable).map(this::summary);
    }

    @Transactional(readOnly = true)
    public InboxCount inboxCount(String email) {
        return new InboxCount(questions.countAwaitingInstructor(scope(email)));
    }

    // ---------- writing ----------

    @Transactional
    public QuestionSummary ask(Long courseId, String email, AskRequest r) {
        Course course = courseService.find(courseId);
        User me = user(email);
        requireParticipant(course, me);
        LessonQuestion question = new LessonQuestion();
        question.setCourse(course);
        question.setUser(me);
        if (r.lessonId() != null) {
            Lesson lesson = lessonRepository.findById(r.lessonId())
                    .filter(l -> l.getSection().getCourse().getId().equals(courseId))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "That lesson is not part of this course"));
            question.setLesson(lesson);
        }
        question.setTitle(r.title().trim());
        question.setBody(blankToNull(r.body()));
        questions.save(question);
        User instructor = course.getInstructor();
        if (!instructor.getId().equals(me.getId())) {
            notifications.notify(instructor, NotificationType.QUESTION, "New question in " + course.getTitle(),
                    me.getFullName() + ": " + question.getTitle(), "/instructor/questions?question=" + question.getId());
        }
        QuestionSummary out = summary(question);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.QuestionAsked, question.getId(), null, out);
        return out;
    }

    @Transactional
    public AnswerView answer(Long questionId, String email, AnswerRequest r) {
        LessonQuestion question = find(questionId);
        User me = user(email);
        boolean manager = requireParticipant(question.getCourse(), me);
        LessonAnswer a = new LessonAnswer();
        a.setQuestion(question);
        a.setUser(me);
        a.setBody(r.body().trim());
        a.setByInstructor(manager);
        answers.save(a);
        question.setAnswerCount(question.getAnswerCount() + 1);
        if (manager) question.setInstructorAnswered(true);
        if (!question.getUser().getId().equals(me.getId())) {
            notifications.notify(question.getUser(), NotificationType.ANSWER,
                    (manager ? "The instructor" : me.getFullName()) + " answered your question",
                    question.getTitle(), "/learn/" + question.getCourse().getId() + "?tab=qa&question=" + question.getId());
        }
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.QuestionAnswered, a.getId(), null, new com.elearning.integration.webhook.WebhookDocuments.AnswerDocument(a.getId(), question.getId(), question.getTitle(),
                question.getCourse().getId(), question.getCourse().getTitle(), me.getId(), me.getFullName(), manager, a.getBody(), a.getCreatedAt()));
        return answer(a);
    }

    /** The asker or a course manager marks the question resolved / open. */
    @Transactional
    public QuestionSummary resolve(Long id, String email, boolean resolved) {
        LessonQuestion question = find(id);
        requireOwnerOrManager(question.getCourse(), question.getUser(), user(email));
        question.setResolved(resolved);
        return summary(question);
    }

    @Transactional
    public void deleteQuestion(Long id, String email) {
        LessonQuestion question = find(id);
        requireOwnerOrManager(question.getCourse(), question.getUser(), user(email));
        questions.delete(question);
    }

    @Transactional
    public void deleteAnswer(Long id, String email) {
        LessonAnswer a = answers.findById(id).orElseThrow(() -> new ResourceNotFoundException("Answer not found"));
        LessonQuestion question = a.getQuestion();
        requireOwnerOrManager(question.getCourse(), a.getUser(), user(email));
        answers.delete(a);
        answers.flush();
        question.setAnswerCount(Math.max(0, question.getAnswerCount() - 1));
        question.setInstructorAnswered(answers.existsByQuestionIdAndByInstructorTrue(question.getId()));
    }

    // ---------- helpers ----------

    /** @return true when the caller manages the course; throws unless they manage it or have access */
    private boolean requireParticipant(Course course, User me) {
        if (courseService.canManage(course, me.getEmail())) return true;
        if (!enrollmentRepository.hasActiveAccess(me.getId(), course.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Enroll in the course to use its Q&A");
        }
        return false;
    }

    private void requireOwnerOrManager(Course course, User owner, User me) {
        if (!owner.getId().equals(me.getId()) && !courseService.canManage(course, me.getEmail())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not allowed");
        }
    }

    private Long scope(String email) {
        return CurrentUser.hasAuthority(PermissionNames.COURSES_MANAGE_ALL) ? null : user(email).getId();
    }

    private LessonQuestion find(Long id) {
        return questions.findById(id).orElseThrow(() -> new ResourceNotFoundException("Question not found"));
    }

    private User user(String email) {
        return userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private QuestionSummary summary(LessonQuestion q) {
        User u = q.getUser();
        Lesson l = q.getLesson();
        return new QuestionSummary(q.getId(), q.getCourse().getId(), q.getCourse().getTitle(), l == null ? null : l.getId(),
                l == null ? null : l.getTitle(), q.getTitle(), q.getBody(), u.getId(), u.getFullName(),
                storageService.publicUrl(u.getAvatarKey()), q.getAnswerCount(), q.isInstructorAnswered(), q.isResolved(),
                q.getCreatedAt());
    }

    private AnswerView answer(LessonAnswer a) {
        User u = a.getUser();
        return new AnswerView(a.getId(), a.getBody(), u.getId(), u.getFullName(), storageService.publicUrl(u.getAvatarKey()),
                a.isByInstructor(), a.getCreatedAt());
    }
}
