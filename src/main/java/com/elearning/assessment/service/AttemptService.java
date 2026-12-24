package com.elearning.assessment.service;

import com.elearning.assessment.dto.AssessmentDtos.*;
import com.elearning.assessment.entity.*;
import com.elearning.assessment.repository.AssessmentRepository;
import com.elearning.assessment.repository.AttemptRepository;
import com.elearning.certificate.service.CertificateService;
import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.course.service.CourseService;
import com.elearning.enrollment.dto.EnrollmentDtos.ProgressRequest;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.enrollment.service.EnrollmentService;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Learner side: start, answer and auto-mark quizzes/exams. */
@Service
@RequiredArgsConstructor
public class AttemptService {
    /** Grace for slow networks after the time limit. */
    private static final int GRACE_SECONDS = 120;

    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final AssessmentRepository assessmentRepository;
    private final AttemptRepository attemptRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final UserRepository userRepository;
    private final AssessmentService assessmentService;
    private final CourseService courseService;
    private final EnrollmentService enrollmentService;
    private final CertificateService certificateService;

    @Transactional
    public LearnerAssessment learnerView(Long assessmentId, String email) {
        Assessment a = assessmentService.find(assessmentId);
        User u = user(email);
        requireAccess(a, email);
        return toLearner(a, u);
    }

    /** Published final exams of a course for the player sidebar. */
    @Transactional
    public List<LearnerAssessment> courseExams(Long courseId, String email) {
        User u = user(email);
        boolean manager = courseService.canManage(courseService.find(courseId), email);
        if (!manager && enrollmentRepository.findActiveByUserEmailAndCourseId(email, courseId).isEmpty()) return List.of();
        return assessmentRepository.findByCourseIdOrderByTypeAscCreatedAtAsc(courseId).stream()
                .filter(a -> a.getType() == AssessmentType.EXAM && (a.isPublished() || manager))
                .map(a -> toLearner(a, u)).toList();
    }

    /** Starts a new attempt, or resumes the one in progress. */
    @Transactional
    public AttemptView start(Long assessmentId, String email) {
        Assessment a = assessmentService.find(assessmentId);
        requireAccess(a, email);
        User u = user(email);
        if (a.getQuestions().isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This has no questions yet");

        Optional<Attempt> open = attemptRepository.findFirstByAssessmentIdAndUserIdAndStatus(a.getId(), u.getId(), AttemptStatus.IN_PROGRESS);
        if (open.isPresent()) {
            if (!isLate(open.get())) return view(open.get());
            expire(open.get());
        }
        if (a.getMaxAttempts() != null && attemptRepository.countByAssessmentIdAndUserId(a.getId(), u.getId()) >= a.getMaxAttempts()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No attempts left (" + a.getMaxAttempts() + " allowed)");
        }
        List<Long> order = a.getQuestions().stream().map(Question::getId).collect(Collectors.toCollection(ArrayList::new));
        if (a.isShuffleQuestions()) Collections.shuffle(order);

        Attempt attempt = new Attempt();
        attempt.setAssessment(a);
        attempt.setUser(u);
        attempt.setStartedAt(LocalDateTime.now());
        if (a.getTimeLimitMinutes() != null) attempt.setDeadlineAt(attempt.getStartedAt().plusMinutes(a.getTimeLimitMinutes()));
        attempt.setQuestionOrder(order.stream().map(String::valueOf).collect(Collectors.joining(",")));
        attempt.setMaxPoints(a.getQuestions().stream().mapToInt(Question::getPoints).sum());
        return view(attemptRepository.save(attempt));
    }

    /** Marks every question: all (and only) the correct options = full points; anything else = 0. */
    @Transactional
    public AttemptResult submit(Long attemptId, String email, SubmitRequest request) {
        Attempt attempt = attemptRepository.findById(attemptId)
                .filter(t -> t.getUser().getEmail().equals(email))
                .orElseThrow(() -> new ResourceNotFoundException("Attempt not found"));
        if (attempt.getStatus() != AttemptStatus.IN_PROGRESS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This attempt was already submitted");
        }
        Assessment a = attempt.getAssessment();
        boolean late = isLate(attempt);
        Map<Long, Set<Long>> chosen = new HashMap<>();
        for (AnswerRequest ans : request.answers()) {
            chosen.put(ans.questionId(), ans.optionIds() == null ? Set.of() : new HashSet<>(ans.optionIds()));
        }

        int score = 0;
        attempt.getAnswers().clear();
        for (Question q : a.getQuestions()) {
            Set<Long> picked = chosen.getOrDefault(q.getId(), Set.of());
            Set<Long> correct = q.getOptions().stream().filter(QuestionOption::isCorrect).map(QuestionOption::getId).collect(Collectors.toSet());
            boolean ok = !late && !picked.isEmpty() && picked.equals(correct);
            AttemptAnswer answer = new AttemptAnswer();
            answer.setAttempt(attempt);
            answer.setQuestion(q);
            answer.setSelectedOptionIds(picked.stream().sorted().map(String::valueOf).collect(Collectors.joining(",")));
            answer.setCorrect(ok);
            answer.setPointsAwarded(ok ? q.getPoints() : 0);
            attempt.getAnswers().add(answer);
            score += answer.getPointsAwarded();
        }
        int max = a.getQuestions().stream().mapToInt(Question::getPoints).sum();
        attempt.setScorePoints(score);
        attempt.setMaxPoints(max);
        attempt.setPercent(max == 0 ? 0 : (int) Math.round(score * 100.0 / max));
        attempt.setPassed(!late && attempt.getPercent() >= a.getPassMarkPercent());
        attempt.setStatus(late ? AttemptStatus.EXPIRED : AttemptStatus.SUBMITTED);
        attempt.setSubmittedAt(LocalDateTime.now());
        attemptRepository.saveAndFlush(attempt);

        String certificate = null;
        if (attempt.isPassed() && enrollmentRepository.findActiveByUserEmailAndCourseId(email, a.getCourse().getId()).isPresent()) {
            if (a.getType() == AssessmentType.QUIZ && a.getLesson() != null) {
                enrollmentService.updateProgress(a.getLesson().getId(), email, new ProgressRequest(true, null));
            }
            certificate = certificateService.issueIfEligible(attempt.getUser(), a.getCourse()).map(c -> c.getCode()).orElse(null);
        }
        AttemptResult out = result(attempt, certificate);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.AttemptSubmitted, attempt.getId(), null, new com.elearning.integration.webhook.WebhookDocuments.AttemptDocument(attempt.getId(), a.getId(), a.getTitle(),
                a.getType().name(), a.getCourse().getId(), a.getCourse().getTitle(), attempt.getUser().getId(), attempt.getUser().getFullName(),
                attempt.getUser().getEmail(), out.scorePoints(), out.maxPoints(), out.percent(), out.passed(), out.passMarkPercent(),
                out.submittedAt(), certificate));
        return out;
    }

    @Transactional(readOnly = true)
    public AttemptResult get(Long attemptId, String email) {
        Attempt attempt = attemptRepository.findById(attemptId).orElseThrow(() -> new ResourceNotFoundException("Attempt not found"));
        if (!attempt.getUser().getEmail().equals(email)) {
            assessmentService.requireManaged(attempt.getAssessment().getId(), email);
        }
        return result(attempt, null);
    }

    @Transactional(readOnly = true)
    public List<AttemptResult> mine(Long assessmentId, String email) {
        User u = user(email);
        return attemptRepository.findByAssessmentIdAndUserIdOrderByStartedAtDesc(assessmentId, u.getId()).stream()
                .filter(t -> t.getStatus() != AttemptStatus.IN_PROGRESS)
                .map(t -> new AttemptResult(t.getId(), assessmentId, t.getAssessment().getTitle(), t.getStatus(), t.getScorePoints(),
                        t.getMaxPoints(), t.getPercent(), t.isPassed(), t.getAssessment().getPassMarkPercent(), t.getSubmittedAt(),
                        List.of(), null))
                .toList();
    }

    // ---------- helpers ----------

    /** Learners need an active enrollment and a published assessment; course managers can preview anything. */
    private void requireAccess(Assessment a, String email) {
        if (courseService.canManage(a.getCourse(), email)) return;
        if (!a.isPublished() || enrollmentRepository.findActiveByUserEmailAndCourseId(email, a.getCourse().getId()).isEmpty()) {
            throw new ResourceNotFoundException("Quiz/exam not found");
        }
    }

    private LearnerAssessment toLearner(Assessment a, User u) {
        List<Attempt> attempts = attemptRepository.findByAssessmentIdAndUserIdOrderByStartedAtDesc(a.getId(), u.getId());
        Long open = attempts.stream().filter(t -> t.getStatus() == AttemptStatus.IN_PROGRESS && !isLate(t))
                .map(Attempt::getId).findFirst().orElse(null);
        Integer best = attempts.stream().filter(t -> t.getStatus() != AttemptStatus.IN_PROGRESS)
                .map(Attempt::getPercent).max(Integer::compareTo).orElse(null);
        boolean canStart = open != null || a.getMaxAttempts() == null || attempts.size() < a.getMaxAttempts();
        return new LearnerAssessment(a.getId(), a.getCourse().getId(), a.getCourse().getTitle(), a.getType(), a.getTitle(),
                a.getDescription(), a.getTimeLimitMinutes(), a.getPassMarkPercent(), a.getMaxAttempts(), a.getQuestions().size(),
                a.getQuestions().stream().mapToInt(Question::getPoints).sum(), attempts.size(), best,
                attempts.stream().anyMatch(Attempt::isPassed), open, canStart && !a.getQuestions().isEmpty());
    }

    private AttemptView view(Attempt t) {
        Map<Long, Question> byId = t.getAssessment().getQuestions().stream().collect(Collectors.toMap(Question::getId, Function.identity()));
        List<QuestionView> questions = Arrays.stream(t.getQuestionOrder().split(","))
                .map(Long::valueOf).map(byId::get).filter(Objects::nonNull)
                .map(q -> assessmentService.questionView(q, false)).toList();
        return new AttemptView(t.getId(), t.getAssessment().getId(), t.getAssessment().getTitle(), t.getAssessment().getType(),
                t.getDeadlineAt(), LocalDateTime.now(), questions);
    }

    private AttemptResult result(Attempt t, String certificateCode) {
        Assessment a = t.getAssessment();
        List<ReviewItem> review = List.of();
        if (a.isShowAnswers()) {
            Map<Long, AttemptAnswer> answers = t.getAnswers().stream().collect(Collectors.toMap(x -> x.getQuestion().getId(), Function.identity()));
            review = a.getQuestions().stream().map(q -> {
                AttemptAnswer ans = answers.get(q.getId());
                List<Long> selected = ans == null || ans.getSelectedOptionIds() == null || ans.getSelectedOptionIds().isBlank()
                        ? List.of() : Arrays.stream(ans.getSelectedOptionIds().split(",")).map(Long::valueOf).toList();
                return new ReviewItem(q.getId(), q.getText(), q.getType(), q.getPoints(), ans == null ? 0 : ans.getPointsAwarded(),
                        ans != null && ans.isCorrect(), selected,
                        q.getOptions().stream().filter(QuestionOption::isCorrect).map(QuestionOption::getId).toList(),
                        q.getExplanation(), assessmentService.questionView(q, false).options());
            }).toList();
        }
        return new AttemptResult(t.getId(), a.getId(), a.getTitle(), t.getStatus(), t.getScorePoints(), t.getMaxPoints(),
                t.getPercent(), t.isPassed(), a.getPassMarkPercent(), t.getSubmittedAt(), review, certificateCode);
    }

    private boolean isLate(Attempt t) {
        return t.getDeadlineAt() != null && LocalDateTime.now().isAfter(t.getDeadlineAt().plusSeconds(GRACE_SECONDS));
    }

    private void expire(Attempt t) {
        t.setStatus(AttemptStatus.EXPIRED);
        t.setSubmittedAt(LocalDateTime.now());
        t.setScorePoints(0);
        t.setPercent(0);
        t.setPassed(false);
    }

    private User user(String email) {
        return userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
