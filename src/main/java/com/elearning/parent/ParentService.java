package com.elearning.parent;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.elearning.assignment.GradebookService;
import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.notification.entity.NotificationType;
import com.elearning.notification.service.NotificationService;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import com.elearning.user.service.AccountService;

import lombok.RequiredArgsConstructor;

/**
 * Parents and guardians: a learner creates a one-time code, the parent enters it, and from then on the parent sees
 * the learner's courses, progress, marks, missing work and certificates (read-only). Either side can unlink.
 */
@Service
@RequiredArgsConstructor
public class ParentService {
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_CHILDREN = 10;

    private final ParentLinkRepository links;
    private final ParentLinkCodeRepository codes;
    private final UserRepository users;
    private final GradebookService gradebook;
    private final NotificationService notifications;
    private final AccountService accounts;

    public record LinkCode(String code, LocalDateTime expiresAt) {
    }

    public record Person(Long id, String name, String email, String avatarUrl, LocalDateTime linkedAt) {
    }

    public record Upcoming(Long courseId, String courseTitle, Long assignmentId, String title, LocalDateTime dueAt) {
    }

    public record ChildSummary(Person child, int courses, int completedCourses, int averageProgress, Integer average,
                               int missing, int certificates, List<Upcoming> dueSoon) {
    }

    public record ChildDetail(ChildSummary summary, List<GradebookService.CourseReport> courses) {
    }

    // ------------------------------------------------------------------ learner side
    @Transactional
    public LinkCode createCode(String email) {
        User me = user(email);
        codes.deleteUnused(me.getId());
        ParentLinkCode c = new ParentLinkCode();
        c.setStudent(me);
        c.setCode(newCode());
        c.setExpiresAt(LocalDateTime.now().plusDays(7));
        codes.save(c);
        return new LinkCode(c.getCode(), c.getExpiresAt());
    }

    @Transactional(readOnly = true)
    public List<Person> myParents(String email) {
        return links.parentsOf(user(email).getId()).stream()
                .map(l -> person(l.getParent(), l.getCreatedAt())).toList();
    }

    @Transactional
    public void removeParent(String email, Long parentId) {
        ParentLink l = links.findByParentIdAndStudentId(parentId, user(email).getId())
                .orElseThrow(() -> new ResourceNotFoundException("Link not found"));
        links.delete(l);
    }

    // ------------------------------------------------------------------ parent side
    @Transactional
    public ChildSummary link(String parentEmail, String rawCode) {
        User parent = user(parentEmail);
        String code = rawCode == null ? "" : rawCode.trim().toUpperCase().replaceAll("[\\s-]", "");
        ParentLinkCode c = codes.findByCode(code).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "That code is not valid. Ask your child to create a new one under My profile → Parents."));
        if (c.getUsedAt() != null || c.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That code has expired or was already used. Ask for a new one.");
        }
        User student = c.getStudent();
        if (student.getId().equals(parent.getId())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot link to your own account");
        if (!links.existsByParentIdAndStudentId(parent.getId(), student.getId())) {
            if (links.countByParentId(parent.getId()) >= MAX_CHILDREN) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "You can follow at most " + MAX_CHILDREN + " learners");
            }
            ParentLink l = new ParentLink();
            l.setParent(parent);
            l.setStudent(student);
            links.save(l);
            notifications.notify(student, NotificationType.INVITATION, parent.getFullName() + " is now following your progress",
                    "They can see your courses, progress and marks. You can remove them under My profile → Parents.", "/profile");
        }
        c.setUsedAt(LocalDateTime.now());
        return summary(student, LocalDateTime.now());
    }

    @Transactional(readOnly = true)
    public List<ChildSummary> children(String parentEmail) {
        return links.childrenOf(user(parentEmail).getId()).stream().map(l -> summary(l.getStudent(), l.getCreatedAt())).toList();
    }

    @Transactional(readOnly = true)
    public ChildDetail child(String parentEmail, Long childId) {
        ParentLink l = links.findByParentIdAndStudentId(user(parentEmail).getId(), childId)
                .orElseThrow(() -> new ResourceNotFoundException("This learner is not linked to your account"));
        List<GradebookService.CourseReport> reports = gradebook.student(childId);
        return new ChildDetail(summary(l.getStudent(), l.getCreatedAt(), reports), reports);
    }

    @Transactional
    public void removeChild(String parentEmail, Long childId) {
        ParentLink l = links.findByParentIdAndStudentId(user(parentEmail).getId(), childId)
                .orElseThrow(() -> new ResourceNotFoundException("Link not found"));
        links.delete(l);
    }

    // ------------------------------------------------------------------ helpers
    private ChildSummary summary(User child, LocalDateTime linkedAt) {
        return summary(child, linkedAt, gradebook.student(child.getId()));
    }

    private ChildSummary summary(User child, LocalDateTime linkedAt, List<GradebookService.CourseReport> reports) {
        LocalDateTime now = LocalDateTime.now(), soon = now.plusDays(7);
        List<Upcoming> due = reports.stream().flatMap(r -> r.items().stream()
                        .filter(i -> i.kind().equals("ASSIGNMENT") && "NONE".equals(i.status()) && i.dueAt() != null
                                && i.dueAt().isAfter(now) && i.dueAt().isBefore(soon))
                        .map(i -> new Upcoming(r.courseId(), r.courseTitle(), i.id(), i.title(), i.dueAt())))
                .sorted((a, b) -> a.dueAt().compareTo(b.dueAt())).toList();
        List<Integer> avgs = reports.stream().map(GradebookService.CourseReport::average).filter(a -> a != null).toList();
        return new ChildSummary(person(child, linkedAt), reports.size(),
                (int) reports.stream().filter(GradebookService.CourseReport::completed).count(),
                reports.isEmpty() ? 0 : (int) Math.round(reports.stream().mapToInt(GradebookService.CourseReport::progress).average().orElse(0)),
                avgs.isEmpty() ? null : (int) Math.round(avgs.stream().mapToInt(Integer::intValue).average().orElse(0)),
                reports.stream().mapToInt(GradebookService.CourseReport::missing).sum(),
                (int) reports.stream().filter(r -> r.certificateCode() != null).count(), due);
    }

    private Person person(User u, LocalDateTime linkedAt) {
        return new Person(u.getId(), u.getFullName(), u.getEmail(), accounts.avatarUrl(u), linkedAt);
    }

    private User user(String email) {
        return users.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private static String newCode() {
        StringBuilder sb = new StringBuilder(8);
        for (int i = 0; i < 8; i++) sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return sb.toString();
    }
}
