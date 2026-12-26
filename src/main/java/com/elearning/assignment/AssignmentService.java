package com.elearning.assignment;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.course.entity.Course;
import com.elearning.course.service.CourseService;
import com.elearning.curriculum.entity.Lesson;
import com.elearning.curriculum.repository.LessonRepository;
import com.elearning.enrollment.entity.Enrollment;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.integration.webhook.WebhookEvent;
import com.elearning.integration.webhook.Webhooks;
import com.elearning.notification.entity.NotificationType;
import com.elearning.notification.service.NotificationService;
import com.elearning.parent.ParentLinkRepository;
import com.elearning.storage.FileKind;
import com.elearning.storage.StorageService;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;

/** Assignments: the teacher sets homework, learners hand it in (text and/or a file), the teacher marks it with feedback. */
@Service
@RequiredArgsConstructor
public class AssignmentService {
    private static final long MAX_FILE_BYTES = 25L * 1024 * 1024;

    private final AssignmentRepository assignments;
    private final SubmissionRepository submissions;
    private final CourseService courseService;
    private final LessonRepository lessons;
    private final EnrollmentRepository enrollments;
    private final UserRepository users;
    private final NotificationService notifications;
    private final ParentLinkRepository parentLinks;
    private final StorageService storage;
    private final Webhooks webhooks;

    public record AssignmentRequest(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 20000) String instructions,
            LocalDateTime dueAt,
            @Min(1) @Max(1000) Integer maxPoints,
            Boolean allowLate,
            Boolean published,
            Long lessonId) {
    }

    public record GradeRequest(@NotNull @Min(0) Integer points, @Size(max = 10000) String feedback) {
    }

    public record SubmissionView(Long id, Long assignmentId, String assignmentTitle, Long courseId, String courseTitle,
                                 Long userId, String userName, String userEmail, String body, String fileName, String fileUrl,
                                 String status, boolean late, LocalDateTime submittedAt, Integer points, int maxPoints,
                                 String feedback, LocalDateTime gradedAt) {
    }

    public record AssignmentView(Long id, Long courseId, String courseTitle, Long lessonId, String lessonTitle, String title,
                                 String instructions, LocalDateTime dueAt, int maxPoints, boolean allowLate, boolean published,
                                 boolean overdue, String attachmentName, String attachmentUrl, LocalDateTime createdAt,
                                 Integer submittedCount, Integer gradedCount, SubmissionView mine) {
    }

    public record RosterRow(Long userId, String name, String email, SubmissionView submission) {
    }

    public record Roster(AssignmentView assignment, List<RosterRow> learners) {
    }

    // ------------------------------------------------------------------ reading
    @Transactional(readOnly = true)
    public List<AssignmentView> list(Long courseId, String email) {
        Course course = courseService.find(courseId);
        if (courseService.canManage(course, email)) {
            List<Assignment> list = assignments.forCourse(courseId);
            Map<Long, long[]> counts = counts(list);
            return list.stream().map(a -> view(a, null, counts.get(a.getId()))).toList();
        }
        User me = requireLearner(courseId, email);
        List<Assignment> list = assignments.publishedForCourse(courseId);
        Map<Long, Submission> mine = mine(me.getId(), list);
        return list.stream().map(a -> view(a, mine.get(a.getId()), null)).toList();
    }

    @Transactional(readOnly = true)
    public AssignmentView get(Long id, String email) {
        Assignment a = find(id);
        if (courseService.canManage(a.getCourse(), email)) return view(a, null, counts(List.of(a)).get(a.getId()));
        if (!a.isPublished()) throw new ResourceNotFoundException("Assignment not found");
        User me = requireLearner(a.getCourse().getId(), email);
        return view(a, submissions.findByAssignmentIdAndUserId(id, me.getId()).orElse(null), null);
    }

    /** Every published assignment in the learner's courses, with their own submission. */
    @Transactional(readOnly = true)
    public List<AssignmentView> mine(String email) {
        User me = user(email);
        List<Long> courseIds = enrollments.findMyLearning(email).stream().map(e -> e.getCourse().getId()).distinct().toList();
        if (courseIds.isEmpty()) return List.of();
        List<Assignment> list = assignments.publishedForCourses(courseIds);
        Map<Long, Submission> mine = mine(me.getId(), list);
        return list.stream().map(a -> view(a, mine.get(a.getId()), null)).toList();
    }

    /** Teacher's marking inbox: submissions waiting for a mark, oldest first. */
    @Transactional(readOnly = true)
    public List<SubmissionView> toGrade(String email) {
        return submissions.toGrade(user(email).getId()).stream().map(this::view).toList();
    }

    /** Every learner in the course with their submission (or none yet). */
    @Transactional(readOnly = true)
    public Roster roster(Long id, String email) {
        Assignment a = find(id);
        courseService.requireManageable(a.getCourse().getId(), email);
        Map<Long, Submission> byUser = submissions.forAssignment(id).stream().collect(Collectors.toMap(s -> s.getUser().getId(), Function.identity()));
        List<Long> learnerIds = new ArrayList<>(enrollments.activeUserIds(a.getCourse().getId(), LocalDateTime.now()));
        byUser.keySet().stream().filter(uid -> !learnerIds.contains(uid)).forEach(learnerIds::add);
        Map<Long, User> people = users.findAllById(learnerIds).stream().collect(Collectors.toMap(User::getId, Function.identity()));
        List<RosterRow> rows = learnerIds.stream().map(people::get).filter(u -> u != null)
                .sorted((x, y) -> String.CASE_INSENSITIVE_ORDER.compare(x.getFullName(), y.getFullName()))
                .map(u -> new RosterRow(u.getId(), u.getFullName(), u.getEmail(), byUser.containsKey(u.getId()) ? view(byUser.get(u.getId())) : null))
                .toList();
        return new Roster(view(a, null, counts(List.of(a)).get(a.getId())), rows);
    }

    // ------------------------------------------------------------------ teacher
    @Transactional
    public AssignmentView create(Long courseId, String email, AssignmentRequest r) {
        Course course = courseService.requireManageable(courseId, email);
        Assignment a = new Assignment();
        a.setCourse(course);
        a.setCreatedBy(user(email));
        apply(a, r);
        assignments.save(a);
        if (a.isPublished()) announce(a);
        return view(a, null, null);
    }

    @Transactional
    public AssignmentView update(Long id, String email, AssignmentRequest r) {
        Assignment a = find(id);
        courseService.requireManageable(a.getCourse().getId(), email);
        boolean wasPublished = a.isPublished();
        apply(a, r);
        if (!wasPublished && a.isPublished()) announce(a);
        return view(a, null, counts(List.of(a)).get(a.getId()));
    }

    @Transactional
    public void delete(Long id, String email) {
        Assignment a = find(id);
        courseService.requireManageable(a.getCourse().getId(), email);
        List<String> files = new ArrayList<>();
        if (a.getAttachmentKey() != null) files.add(a.getAttachmentKey());
        List<Submission> subs = submissions.forAssignment(id);
        subs.stream().map(Submission::getFileKey).filter(k -> k != null).forEach(files::add);
        submissions.deleteAll(subs);
        submissions.flush();
        assignments.delete(a);
        com.elearning.common.util.TransactionUtils.afterCommit(() -> files.forEach(storage::delete));
    }

    @Transactional
    public AssignmentView uploadAttachment(Long id, String email, MultipartFile file) {
        Assignment a = find(id);
        courseService.requireManageable(a.getCourse().getId(), email);
        checkFile(file);
        String old = a.getAttachmentKey();
        a.setAttachmentKey(storage.store("assignments/" + id, file, FileKind.DOCUMENT));
        a.setAttachmentName(cleanName(file.getOriginalFilename()));
        if (old != null) com.elearning.common.util.TransactionUtils.afterCommit(() -> storage.delete(old));
        return view(a, null, counts(List.of(a)).get(a.getId()));
    }

    @Transactional
    public AssignmentView removeAttachment(Long id, String email) {
        Assignment a = find(id);
        courseService.requireManageable(a.getCourse().getId(), email);
        String old = a.getAttachmentKey();
        a.setAttachmentKey(null);
        a.setAttachmentName(null);
        if (old != null) com.elearning.common.util.TransactionUtils.afterCommit(() -> storage.delete(old));
        return view(a, null, counts(List.of(a)).get(a.getId()));
    }

    @Transactional
    public SubmissionView grade(Long submissionId, String email, GradeRequest r) {
        Submission s = submissions.findById(submissionId).orElseThrow(() -> new ResourceNotFoundException("Submission not found"));
        Assignment a = s.getAssignment();
        courseService.requireManageable(a.getCourse().getId(), email);
        if (r.points() > a.getMaxPoints()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Points cannot be more than " + a.getMaxPoints());
        }
        boolean first = s.getStatus() != Submission.Status.GRADED;
        s.setPoints(r.points());
        s.setFeedback(r.feedback() == null || r.feedback().isBlank() ? null : r.feedback().trim());
        s.setStatus(Submission.Status.GRADED);
        s.setGradedAt(LocalDateTime.now());
        s.setGradedBy(user(email));
        SubmissionView out = view(s);
        String title = (first ? "Marked: " : "Mark updated: ") + a.getTitle();
        String body = a.getCourse().getTitle() + " — " + r.points() + "/" + a.getMaxPoints() + (s.getFeedback() == null ? "" : ". Feedback: " + preview(s.getFeedback()));
        notifications.notify(s.getUser(), NotificationType.GRADE, title, body, "/assignments?open=" + a.getId());
        List<Long> parents = parentLinks.parentIds(s.getUser().getId());
        if (!parents.isEmpty()) {
            notifications.notifyAll(parents, null, NotificationType.GRADE, s.getUser().getFullName() + " — " + title, body,
                    "/parent/children?child=" + s.getUser().getId());
        }
        webhooks.publish(WebhookEvent.AssignmentGraded, s.getId(), null, out);
        return out;
    }

    // ------------------------------------------------------------------ learner
    @Transactional
    public SubmissionView submit(Long id, String email, String body, MultipartFile file) {
        Assignment a = find(id);
        if (!a.isPublished()) throw new ResourceNotFoundException("Assignment not found");
        User me = requireLearner(a.getCourse().getId(), email);
        boolean hasText = body != null && !body.isBlank();
        boolean hasFile = file != null && !file.isEmpty();
        Submission s = submissions.findByAssignmentIdAndUserId(id, me.getId()).orElse(null);
        if (!hasText && !hasFile && (s == null || s.getFileKey() == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Write an answer or attach a file");
        }
        if (s != null && s.getStatus() == Submission.Status.GRADED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This assignment has already been marked");
        }
        LocalDateTime now = LocalDateTime.now();
        boolean late = a.getDueAt() != null && now.isAfter(a.getDueAt());
        if (late && !a.isAllowLate()) throw new ResponseStatusException(HttpStatus.CONFLICT, "The due date has passed and late work is not accepted");
        if (body != null && body.length() > 50000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The answer is too long");
        boolean first = s == null;
        if (s == null) {
            s = new Submission();
            s.setAssignment(a);
            s.setUser(me);
        }
        s.setBody(hasText ? body.trim() : null);
        if (hasFile) {
            checkFile(file);
            String old = s.getFileKey();
            s.setFileKey(storage.store("submissions/" + id, file, FileKind.DOCUMENT));
            s.setFileName(cleanName(file.getOriginalFilename()));
            if (old != null) com.elearning.common.util.TransactionUtils.afterCommit(() -> storage.delete(old));
        }
        s.setStatus(Submission.Status.SUBMITTED);
        s.setLate(late);
        s.setSubmittedAt(now);
        submissions.save(s);
        SubmissionView out = view(s);
        User teacher = a.getCourse().getInstructor();
        if (teacher != null && !teacher.getId().equals(me.getId())) {
            notifications.notify(teacher, NotificationType.SUBMISSION, (first ? "New submission: " : "Re-submitted: ") + a.getTitle(),
                    me.getFullName() + " — " + a.getCourse().getTitle() + (late ? " (late)" : ""), "/instructor/assignments?course="
                            + a.getCourse().getId() + "&open=" + a.getId());
        }
        webhooks.publish(WebhookEvent.AssignmentSubmitted, s.getId(), null, out);
        return out;
    }

    // ------------------------------------------------------------------ helpers
    private void announce(Assignment a) {
        String due = a.getDueAt() == null ? "" : " Due " + a.getDueAt().toLocalDate() + ".";
        notifications.notifyAll(enrollments.activeUserIds(a.getCourse().getId(), LocalDateTime.now()), null, NotificationType.ASSIGNMENT,
                a.getCourse().getTitle() + ": " + a.getTitle(), "New assignment." + due, "/assignments?open=" + a.getId());
        webhooks.publish(WebhookEvent.AssignmentPublished, a.getId(), null, view(a, null, null));
    }

    private void apply(Assignment a, AssignmentRequest r) {
        a.setTitle(r.title().trim());
        a.setInstructions(r.instructions() == null || r.instructions().isBlank() ? null : r.instructions().trim());
        a.setDueAt(r.dueAt());
        a.setMaxPoints(r.maxPoints() == null ? 100 : r.maxPoints());
        a.setAllowLate(r.allowLate() == null || r.allowLate());
        a.setPublished(Boolean.TRUE.equals(r.published()));
        if (r.lessonId() == null) {
            a.setLesson(null);
        } else {
            Lesson l = lessons.findById(r.lessonId()).orElseThrow(() -> new ResourceNotFoundException("Lesson not found"));
            if (!l.getSection().getCourse().getId().equals(a.getCourse().getId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That lesson belongs to another course");
            }
            a.setLesson(l);
        }
    }

    private User requireLearner(Long courseId, String email) {
        Enrollment e = enrollments.findActiveByUserEmailAndCourseId(email, courseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Enroll in the course to see its assignments"));
        return e.getUser();
    }

    private User user(String email) {
        return users.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private Assignment find(Long id) {
        return assignments.findById(id).orElseThrow(() -> new ResourceNotFoundException("Assignment not found"));
    }

    private Map<Long, long[]> counts(List<Assignment> list) {
        Map<Long, long[]> out = new HashMap<>();
        if (list.isEmpty()) return out;
        for (Object[] row : submissions.counts(list.stream().map(Assignment::getId).toList())) {
            out.put((Long) row[0], new long[]{((Number) row[1]).longValue(), row[2] == null ? 0 : ((Number) row[2]).longValue()});
        }
        return out;
    }

    private Map<Long, Submission> mine(Long userId, List<Assignment> list) {
        if (list.isEmpty()) return Map.of();
        return submissions.forUser(userId, list.stream().map(Assignment::getId).toList()).stream()
                .collect(Collectors.toMap(s -> s.getAssignment().getId(), Function.identity()));
    }

    private static void checkFile(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The file is empty");
        if (file.getSize() > MAX_FILE_BYTES) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Files can be at most 25 MB");
    }

    private static String cleanName(String name) {
        if (name == null || name.isBlank()) return "file";
        String n = name.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1);
        return n.length() > 200 ? n.substring(n.length() - 200) : n;
    }

    private static String preview(String s) {
        String flat = s.replaceAll("\\s+", " ").trim();
        return flat.length() <= 160 ? flat : flat.substring(0, 159) + "…";
    }

    private AssignmentView view(Assignment a, Submission mine, long[] counts) {
        Course c = a.getCourse();
        Lesson l = a.getLesson();
        boolean overdue = a.getDueAt() != null && LocalDateTime.now().isAfter(a.getDueAt());
        return new AssignmentView(a.getId(), c.getId(), c.getTitle(), l == null ? null : l.getId(), l == null ? null : l.getTitle(),
                a.getTitle(), a.getInstructions(), a.getDueAt(), a.getMaxPoints(), a.isAllowLate(), a.isPublished(), overdue,
                a.getAttachmentName(), a.getAttachmentKey() == null ? null : storage.privateUrl(a.getAttachmentKey()), a.getCreatedAt(),
                counts == null ? null : (int) counts[0], counts == null ? null : (int) counts[1], mine == null ? null : view(mine));
    }

    private SubmissionView view(Submission s) {
        Assignment a = s.getAssignment();
        User u = s.getUser();
        return new SubmissionView(s.getId(), a.getId(), a.getTitle(), a.getCourse().getId(), a.getCourse().getTitle(), u.getId(),
                u.getFullName(), u.getEmail(), s.getBody(), s.getFileName(), s.getFileKey() == null ? null : storage.privateUrl(s.getFileKey()),
                s.getStatus().name(), s.isLate(), s.getSubmittedAt(), s.getPoints(), a.getMaxPoints(), s.getFeedback(), s.getGradedAt());
    }
}
