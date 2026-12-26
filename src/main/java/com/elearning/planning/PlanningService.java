package com.elearning.planning;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.util.Paging;
import com.elearning.course.entity.ClassLevel;
import com.elearning.course.service.CourseService;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Detailed Lesson Plans and Schemes of Work: teachers write them, heads of department check them, both export to PDF. */
@Service
public class PlanningService {
    private final LessonPlanRepository plans;
    private final SchemeRepository schemes;
    private final UserRepository users;
    private final CourseService courses;
    private final JsonMapper json;

    public PlanningService(LessonPlanRepository plans, SchemeRepository schemes, UserRepository users, CourseService courses, JsonMapper json) {
        this.plans = plans;
        this.schemes = schemes;
        this.users = users;
        this.courses = courses;
        this.json = json;
    }

    /** One row of the lesson development table. */
    public record Step(@Size(max = 120) String stage, Integer minutes, @Size(max = 4000) String teacher, @Size(max = 4000) String learners) {
    }

    public record PlanRequest(Long courseId, Long schemeId, Integer schemeWeek, @Size(max = 150) String schoolName,
                              @NotBlank @Size(max = 120) String subject, @Size(max = 20) String classLevel, @Size(max = 60) String className,
                              LocalDate lessonDate, @Size(max = 10) String startTime, @Min(1) @Max(600) Integer durationMinutes,
                              @Min(0) @Max(500) Integer learnersCount, @NotBlank @Size(max = 255) String topic, @Size(max = 255) String subTopic,
                              @Size(max = 8000) String objectives, @Size(max = 8000) String competences, @Size(max = 8000) String values,
                              @Size(max = 8000) String assumedKnowledge, @Size(max = 8000) String media, @Size(max = 8000) String references,
                              @Size(max = 8000) String methods, @Valid @Size(max = 30) List<Step> steps, @Size(max = 8000) String assessment,
                              @Size(max = 8000) String homework, @Size(max = 8000) String evaluation, @Size(max = 20) String status) {
    }

    public record PlanView(Long id, Long teacherId, String teacherName, Long courseId, String courseTitle, Long schemeId, Integer schemeWeek,
                           String schoolName, String subject, String classLevel, String classLabel, String className, LocalDate lessonDate,
                           String startTime, Integer durationMinutes, Integer learnersCount, String topic, String subTopic, String objectives,
                           String competences, String values, String assumedKnowledge, String media, String references, String methods,
                           List<Step> steps, String assessment, String homework, String evaluation, String status, String supervisorComment,
                           String checkedBy, LocalDateTime checkedAt, LocalDateTime updatedAt) {
    }

    public record WeekRow(Integer weekNo, LocalDate weekEnding, @Size(max = 255) String topic, @Size(max = 4000) String objectives,
                          @Size(max = 4000) String competences, @Size(max = 4000) String content, @Size(max = 4000) String methods,
                          @Size(max = 4000) String media, @Size(max = 4000) String references, @Size(max = 4000) String evaluation) {
    }

    public record SchemeRequest(Long courseId, @Size(max = 150) String schoolName, @NotBlank @Size(max = 120) String subject,
                                @Size(max = 20) String classLevel, @Size(max = 60) String className, @Min(1) @Max(3) int term,
                                @Min(2000) @Max(2100) int year, @Size(max = 8000) String aims, @Valid @Size(max = 20) List<WeekRow> weeks) {
    }

    public record SchemeView(Long id, Long teacherId, String teacherName, Long courseId, String courseTitle, String schoolName, String subject,
                             String classLevel, String classLabel, String className, int term, int year, String aims, List<WeekRow> weeks,
                             int plans, LocalDateTime updatedAt) {
    }

    // ------------------------------------------------------------------ lesson plans
    @Transactional(readOnly = true)
    public Page<PlanView> myPlans(String email, String q, int page, int size) {
        return plans.mine(user(email).getId(), Paging.like(q), Paging.of(page, size)).map(this::view);
    }

    @Transactional(readOnly = true)
    public Page<PlanView> allPlans(String status, String q, int page, int size) {
        return plans.all(status == null || status.isBlank() ? null : status, Paging.like(q), Paging.of(page, size)).map(this::view);
    }

    @Transactional(readOnly = true)
    public PlanView getPlan(Long id, String email) {
        return view(readable(plan(id), email));
    }

    @Transactional
    public PlanView createPlan(String email, PlanRequest r) {
        LessonPlan p = new LessonPlan();
        p.setTeacher(user(email));
        apply(p, r, email);
        plans.save(p);
        return view(p);
    }

    @Transactional
    public PlanView updatePlan(Long id, String email, PlanRequest r) {
        LessonPlan p = owned(plan(id), email);
        apply(p, r, email);
        return view(p);
    }

    @Transactional
    public PlanView duplicatePlan(Long id, String email) {
        LessonPlan src = readable(plan(id), email);
        LessonPlan p = new LessonPlan();
        p.setTeacher(user(email));
        p.setCourse(src.getCourse());
        p.setScheme(src.getTeacher().getEmail().equalsIgnoreCase(email) ? src.getScheme() : null);
        p.setSchemeWeek(src.getSchemeWeek());
        p.setSchoolName(src.getSchoolName());
        p.setSubject(src.getSubject());
        p.setClassLevel(src.getClassLevel());
        p.setClassName(src.getClassName());
        p.setDurationMinutes(src.getDurationMinutes());
        p.setLearnersCount(src.getLearnersCount());
        p.setTopic(src.getTopic());
        p.setSubTopic(src.getSubTopic());
        p.setObjectives(src.getObjectives());
        p.setCompetences(src.getCompetences());
        p.setValues(src.getValues());
        p.setAssumedKnowledge(src.getAssumedKnowledge());
        p.setMedia(src.getMedia());
        p.setReferences(src.getReferences());
        p.setMethods(src.getMethods());
        p.setStepsJson(src.getStepsJson());
        p.setAssessment(src.getAssessment());
        p.setHomework(src.getHomework());
        p.setStatus("DRAFT");
        plans.save(p);
        return view(p);
    }

    @Transactional
    public void deletePlan(Long id, String email) {
        plans.delete(owned(plan(id), email));
    }

    /** Head of department / head: comment and stamp the plan as checked. */
    @Transactional
    public PlanView review(Long id, String email, String comment) {
        LessonPlan p = plan(id);
        if (!canReview()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only heads of department can check plans");
        p.setSupervisorComment(comment == null || comment.isBlank() ? null : comment.trim());
        p.setCheckedBy(user(email).getFullName());
        p.setCheckedAt(LocalDateTime.now());
        if (!"TAUGHT".equals(p.getStatus())) p.setStatus("CHECKED");
        return view(p);
    }

    public LessonPlan planForPdf(Long id, String email) {
        return readable(plan(id), email);
    }

    // ------------------------------------------------------------------ schemes
    @Transactional(readOnly = true)
    public List<SchemeView> mySchemes(String email) {
        return schemes.mine(user(email).getId()).stream().map(this::view).toList();
    }

    @Transactional(readOnly = true)
    public List<SchemeView> allSchemes() {
        return schemes.all().stream().map(this::view).toList();
    }

    @Transactional(readOnly = true)
    public SchemeView getScheme(Long id, String email) {
        return view(readable(scheme(id), email));
    }

    @Transactional
    public SchemeView createScheme(String email, SchemeRequest r) {
        SchemeOfWork s = new SchemeOfWork();
        s.setTeacher(user(email));
        apply(s, r, email);
        schemes.save(s);
        return view(s);
    }

    @Transactional
    public SchemeView updateScheme(Long id, String email, SchemeRequest r) {
        SchemeOfWork s = owned(scheme(id), email);
        apply(s, r, email);
        return view(s);
    }

    @Transactional
    public void deleteScheme(Long id, String email) {
        schemes.delete(owned(scheme(id), email));
    }

    public SchemeOfWork schemeForPdf(Long id, String email) {
        return readable(scheme(id), email);
    }

    // ------------------------------------------------------------------ helpers
    private void apply(LessonPlan p, PlanRequest r, String email) {
        p.setCourse(r.courseId() == null ? null : courses.requireManageable(r.courseId(), email));
        if (r.schemeId() != null) {
            SchemeOfWork s = owned(scheme(r.schemeId()), email);
            p.setScheme(s);
        } else p.setScheme(null);
        p.setSchemeWeek(r.schemeWeek());
        p.setSchoolName(t(r.schoolName()));
        p.setSubject(r.subject().trim());
        ClassLevel cl = ClassLevel.parse(r.classLevel());
        p.setClassLevel(cl == null ? null : cl.name());
        p.setClassName(t(r.className()));
        p.setLessonDate(r.lessonDate());
        p.setStartTime(t(r.startTime()));
        p.setDurationMinutes(r.durationMinutes());
        p.setLearnersCount(r.learnersCount());
        p.setTopic(r.topic().trim());
        p.setSubTopic(t(r.subTopic()));
        p.setObjectives(t(r.objectives()));
        p.setCompetences(t(r.competences()));
        p.setValues(t(r.values()));
        p.setAssumedKnowledge(t(r.assumedKnowledge()));
        p.setMedia(t(r.media()));
        p.setReferences(t(r.references()));
        p.setMethods(t(r.methods()));
        List<Step> steps = r.steps() == null ? List.of() : r.steps().stream()
                .filter(s -> s != null && !(blank(s.stage()) && blank(s.teacher()) && blank(s.learners()))).toList();
        p.setStepsJson(json.writeValueAsString(steps));
        p.setAssessment(t(r.assessment()));
        p.setHomework(t(r.homework()));
        p.setEvaluation(t(r.evaluation()));
        String st = r.status() == null ? "DRAFT" : r.status().trim().toUpperCase(Locale.ROOT);
        if (!List.of("DRAFT", "READY", "TAUGHT", "CHECKED").contains(st)) st = "DRAFT";
        if ("CHECKED".equals(st) && p.getCheckedAt() == null) st = "READY";
        p.setStatus(st);
    }

    private void apply(SchemeOfWork s, SchemeRequest r, String email) {
        s.setCourse(r.courseId() == null ? null : courses.requireManageable(r.courseId(), email));
        s.setSchoolName(t(r.schoolName()));
        s.setSubject(r.subject().trim());
        ClassLevel cl = ClassLevel.parse(r.classLevel());
        s.setClassLevel(cl == null ? null : cl.name());
        s.setClassName(t(r.className()));
        s.setTerm(r.term());
        s.setYear(r.year());
        s.setAims(t(r.aims()));
        s.getWeeks().clear();
        int i = 0;
        for (WeekRow w : r.weeks() == null ? List.<WeekRow>of() : r.weeks()) {
            if (w == null || blank(w.topic())) continue;
            SchemeWeek x = new SchemeWeek();
            x.setScheme(s);
            x.setWeekNo(w.weekNo() == null ? i + 1 : w.weekNo());
            x.setWeekEnding(w.weekEnding());
            x.setTopic(w.topic().trim());
            x.setObjectives(t(w.objectives()));
            x.setCompetences(t(w.competences()));
            x.setContent(t(w.content()));
            x.setMethods(t(w.methods()));
            x.setMedia(t(w.media()));
            x.setReferences(t(w.references()));
            x.setEvaluation(t(w.evaluation()));
            x.setSortOrder(i++);
            s.getWeeks().add(x);
        }
    }

    List<Step> steps(LessonPlan p) {
        if (p.getStepsJson() == null || p.getStepsJson().isBlank()) return List.of();
        return json.readValue(p.getStepsJson(), new TypeReference<List<Step>>() {});
    }

    private PlanView view(LessonPlan p) {
        User t = p.getTeacher();
        return new PlanView(p.getId(), t.getId(), t.getFullName(), p.getCourse() == null ? null : p.getCourse().getId(),
                p.getCourse() == null ? null : p.getCourse().getTitle(), p.getScheme() == null ? null : p.getScheme().getId(), p.getSchemeWeek(),
                p.getSchoolName(), p.getSubject(), p.getClassLevel(), ClassLevel.labelOf(p.getClassLevel()), p.getClassName(), p.getLessonDate(),
                p.getStartTime(), p.getDurationMinutes(), p.getLearnersCount(), p.getTopic(), p.getSubTopic(), p.getObjectives(), p.getCompetences(),
                p.getValues(), p.getAssumedKnowledge(), p.getMedia(), p.getReferences(), p.getMethods(), steps(p), p.getAssessment(), p.getHomework(),
                p.getEvaluation(), p.getStatus(), p.getSupervisorComment(), p.getCheckedBy(), p.getCheckedAt(), p.getUpdatedAt());
    }

    private SchemeView view(SchemeOfWork s) {
        User t = s.getTeacher();
        List<WeekRow> weeks = new ArrayList<>();
        for (SchemeWeek w : s.getWeeks()) weeks.add(new WeekRow(w.getWeekNo(), w.getWeekEnding(), w.getTopic(), w.getObjectives(), w.getCompetences(),
                w.getContent(), w.getMethods(), w.getMedia(), w.getReferences(), w.getEvaluation()));
        int planCount = s.getId() == null ? 0 : plans.findBySchemeIdOrderBySchemeWeekAscLessonDateAsc(s.getId()).size();
        return new SchemeView(s.getId(), t.getId(), t.getFullName(), s.getCourse() == null ? null : s.getCourse().getId(),
                s.getCourse() == null ? null : s.getCourse().getTitle(), s.getSchoolName(), s.getSubject(), s.getClassLevel(),
                ClassLevel.labelOf(s.getClassLevel()), s.getClassName(), s.getTerm(), s.getYear(), s.getAims(), weeks, planCount, s.getUpdatedAt());
    }

    private <T> T readable(T item, String email) {
        User owner = item instanceof LessonPlan p ? p.getTeacher() : ((SchemeOfWork) item).getTeacher();
        if (owner.getEmail().equalsIgnoreCase(email) || canReview()) return item;
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This plan belongs to another teacher");
    }

    private <T> T owned(T item, String email) {
        User owner = item instanceof LessonPlan p ? p.getTeacher() : ((SchemeOfWork) item).getTeacher();
        if (owner.getEmail().equalsIgnoreCase(email)) return item;
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the teacher who wrote it can change it");
    }

    private static boolean canReview() {
        var a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getAuthorities().stream().anyMatch(g -> "plans.review".equals(g.getAuthority()));
    }

    private LessonPlan plan(Long id) {
        return plans.findById(id).orElseThrow(() -> new ResourceNotFoundException("Lesson plan not found"));
    }

    private SchemeOfWork scheme(Long id) {
        return schemes.findById(id).orElseThrow(() -> new ResourceNotFoundException("Scheme of work not found"));
    }

    private User user(String email) {
        return users.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private static String t(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
