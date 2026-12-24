package com.elearning.assessment.service;

import com.elearning.assessment.dto.AssessmentDtos.*;
import com.elearning.assessment.entity.*;
import com.elearning.assessment.repository.AssessmentRepository;
import com.elearning.assessment.repository.AttemptRepository;
import com.elearning.assessment.repository.QuestionRepository;
import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.security.CurrentUser;
import com.elearning.course.entity.Course;
import com.elearning.course.service.CourseService;
import com.elearning.curriculum.entity.Lesson;
import com.elearning.curriculum.entity.LessonType;
import com.elearning.curriculum.repository.LessonRepository;
import com.elearning.rbac.entity.PermissionNames;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.stream.Collectors;

/** Instructor side of quizzes & exams: settings, questions, results. */
@Service
@RequiredArgsConstructor
public class AssessmentService {
    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final AssessmentRepository assessmentRepository;
    private final QuestionRepository questionRepository;
    private final AttemptRepository attemptRepository;
    private final LessonRepository lessonRepository;
    private final UserRepository userRepository;
    private final CourseService courseService;

    // ---------- assessments ----------

    @Transactional(readOnly = true)
    public List<AssessmentSummary> forCourse(Long courseId, String email) {
        courseService.requireManageable(courseId, email);
        return assessmentRepository.findByCourseIdOrderByTypeAscCreatedAtAsc(courseId).stream().map(this::summary).toList();
    }

    /** Every quiz/exam of the instructor's courses (all courses for admins). */
    @Transactional(readOnly = true)
    public List<AssessmentSummary> mine(String email) {
        List<Assessment> list = CurrentUser.hasAuthority(PermissionNames.COURSES_MANAGE_ALL)
                ? assessmentRepository.findAllWithCourse()
                : assessmentRepository.findByInstructor(user(email).getId());
        return list.stream().map(this::summary).toList();
    }

    @Transactional(readOnly = true)
    public AssessmentDetail detail(Long id, String email) {
        Assessment a = requireManaged(id, email);
        return new AssessmentDetail(summary(a), a.getQuestions().stream().map(q -> questionView(q, true)).toList());
    }

    @Transactional
    public AssessmentSummary create(Long courseId, String email, AssessmentRequest r) {
        Course course = courseService.requireManageable(courseId, email);
        Assessment a = new Assessment();
        a.setCourse(course);
        a.setType(r.type());
        if (r.type() == AssessmentType.QUIZ) {
            if (r.lessonId() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A quiz belongs to a QUIZ lesson");
            Lesson lesson = lessonRepository.findById(r.lessonId())
                    .filter(l -> l.getSection().getCourse().getId().equals(courseId) && l.getType() == LessonType.QUIZ)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pick a QUIZ lesson of this course"));
            if (assessmentRepository.findByLessonId(lesson.getId()).isPresent()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This lesson already has a quiz");
            }
            a.setLesson(lesson);
        }
        apply(a, r);
        return summary(assessmentRepository.save(a));
    }

    @Transactional
    public AssessmentSummary update(Long id, String email, AssessmentRequest r) {
        Assessment a = requireManaged(id, email);
        boolean wasPublished = a.isPublished();
        apply(a, r);
        AssessmentSummary out = summary(a);
        if (!wasPublished && a.isPublished()) webhooks.publish(com.elearning.integration.webhook.WebhookEvent.AssessmentPublished, a.getId(), null, out);
        return out;
    }

    @Transactional
    public void delete(Long id, String email) {
        assessmentRepository.delete(requireManaged(id, email));
    }

    // ---------- questions ----------

    @Transactional
    public QuestionView addQuestion(Long assessmentId, String email, QuestionRequest r) {
        Assessment a = requireManaged(assessmentId, email);
        Question q = new Question();
        q.setAssessment(a);
        q.setSortOrder(questionRepository.maxSortOrder(assessmentId) + 1);
        applyQuestion(q, r);
        a.getQuestions().add(q);
        return questionView(questionRepository.save(q), true);
    }

    @Transactional
    public QuestionView updateQuestion(Long questionId, String email, QuestionRequest r) {
        Question q = question(questionId);
        requireManaged(q.getAssessment().getId(), email);
        applyQuestion(q, r);
        return questionView(q, true);
    }

    @Transactional
    public void deleteQuestion(Long questionId, String email) {
        Question q = question(questionId);
        Assessment a = requireManaged(q.getAssessment().getId(), email);
        a.getQuestions().remove(q);
    }

    /** Validates and stores a question (used by the editor and the spreadsheet import). */
    public void applyQuestion(Question q, QuestionRequest r) {
        List<OptionRequest> opts = r.type() == QuestionType.TRUE_FALSE && r.options().size() != 2
                ? List.of(new OptionRequest("True", false), new OptionRequest("False", false)) : r.options();
        long correct = opts.stream().filter(OptionRequest::correct).count();
        if (correct == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mark at least one correct option");
        if (r.type() != QuestionType.MULTIPLE && correct > 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only one option can be correct for " + r.type());
        }
        q.setText(r.text().trim());
        q.setType(r.type());
        q.setPoints(r.points());
        q.setExplanation(r.explanation() == null || r.explanation().isBlank() ? null : r.explanation().trim());
        q.getOptions().clear();
        int i = 0;
        for (OptionRequest o : opts) {
            QuestionOption opt = new QuestionOption();
            opt.setQuestion(q);
            opt.setText(o.text().trim());
            opt.setCorrect(o.correct());
            opt.setSortOrder(++i);
            q.getOptions().add(opt);
        }
    }

    // ---------- results ----------

    /** One row per learner with their best finished attempt. */
    @Transactional(readOnly = true)
    public List<ResultRow> results(Long assessmentId, String email) {
        requireManaged(assessmentId, email);
        return rows(attemptRepository.findFinished(assessmentId));
    }

    public List<ResultRow> rows(List<Attempt> finished) {
        Map<Long, List<Attempt>> byUser = finished.stream()
                .collect(Collectors.groupingBy(a -> a.getUser().getId(), LinkedHashMap::new, Collectors.toList()));
        return byUser.values().stream().map(list -> {
            Attempt best = list.stream().max(Comparator.comparingInt(Attempt::getPercent)).orElseThrow();
            Attempt last = list.stream().filter(a -> a.getSubmittedAt() != null)
                    .max(Comparator.comparing(Attempt::getSubmittedAt)).orElse(best);
            User u = best.getUser();
            return new ResultRow(u.getId(), u.getFullName(), u.getEmail(), list.size(), best.getPercent(),
                    best.getScorePoints(), best.getMaxPoints(), list.stream().anyMatch(Attempt::isPassed), last.getSubmittedAt());
        }).toList();
    }

    // ---------- shared ----------

    public Assessment requireManaged(Long id, String email) {
        Assessment a = find(id);
        courseService.requireManageable(a.getCourse().getId(), email);
        return a;
    }

    public Assessment find(Long id) {
        return assessmentRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Quiz/exam not found"));
    }

    public AssessmentSummary summary(Assessment a) {
        List<ResultRow> rows = rows(attemptRepository.findFinished(a.getId()));
        Integer avg = rows.isEmpty() ? null : (int) Math.round(rows.stream().mapToInt(ResultRow::bestPercent).average().orElse(0));
        Integer passRate = rows.isEmpty() ? null : (int) Math.round(rows.stream().filter(ResultRow::passed).count() * 100.0 / rows.size());
        return new AssessmentSummary(a.getId(), a.getCourse().getId(), a.getCourse().getTitle(),
                a.getLesson() == null ? null : a.getLesson().getId(), a.getType(), a.getTitle(), a.getDescription(),
                a.getTimeLimitMinutes(), a.getPassMarkPercent(), a.getMaxAttempts(), a.isShuffleQuestions(), a.isShowAnswers(),
                a.isPublished(), a.getQuestions().size(), a.getQuestions().stream().mapToInt(Question::getPoints).sum(),
                rows.size(), avg, passRate);
    }

    /** withAnswers=false hides which options are correct and the explanation (learner view). */
    public QuestionView questionView(Question q, boolean withAnswers) {
        return new QuestionView(q.getId(), q.getText(), q.getType(), q.getPoints(), withAnswers ? q.getExplanation() : null,
                q.getSortOrder(), q.getOptions().stream()
                .map(o -> new OptionView(o.getId(), o.getText(), withAnswers ? o.isCorrect() : null)).toList());
    }

    private void apply(Assessment a, AssessmentRequest r) {
        a.setTitle(r.title().trim());
        a.setDescription(r.description() == null || r.description().isBlank() ? null : r.description().trim());
        a.setTimeLimitMinutes(r.timeLimitMinutes());
        a.setPassMarkPercent(r.passMarkPercent());
        a.setMaxAttempts(r.maxAttempts());
        a.setShuffleQuestions(r.shuffleQuestions());
        a.setShowAnswers(r.showAnswers());
        if (r.published() && a.getQuestions().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Add questions before publishing");
        }
        a.setPublished(r.published());
    }

    private Question question(Long id) {
        return questionRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Question not found"));
    }

    private User user(String email) {
        return userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
