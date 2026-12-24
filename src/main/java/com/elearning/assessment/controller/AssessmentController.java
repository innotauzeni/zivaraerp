package com.elearning.assessment.controller;

import com.elearning.assessment.dto.AssessmentDtos.*;
import com.elearning.assessment.service.AssessmentService;
import com.elearning.assessment.service.AssessmentSpreadsheets;
import com.elearning.assessment.service.AttemptService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** Quizzes & exams. Course ownership is checked in the services (no extra permission needed). */
@RestController
@RequiredArgsConstructor
public class AssessmentController {
    private static final MediaType XLSX = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final AssessmentService assessments;
    private final AttemptService attempts;
    private final AssessmentSpreadsheets sheets;

    // ---------- instructor ----------

    @GetMapping("/courses/{courseId}/assessments")
    public List<AssessmentSummary> forCourse(@PathVariable Long courseId, Authentication auth) {
        return assessments.forCourse(courseId, auth.getName());
    }

    @PostMapping("/courses/{courseId}/assessments")
    public ResponseEntity<AssessmentSummary> create(@PathVariable Long courseId, Authentication auth,
                                                    @Valid @RequestBody AssessmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(assessments.create(courseId, auth.getName(), request));
    }

    @GetMapping("/assessments/mine")
    public List<AssessmentSummary> mine(Authentication auth) { return assessments.mine(auth.getName()); }

    @GetMapping("/assessments/{id}/manage")
    public AssessmentDetail manage(@PathVariable Long id, Authentication auth) { return assessments.detail(id, auth.getName()); }

    @PutMapping("/assessments/{id}")
    public AssessmentSummary update(@PathVariable Long id, Authentication auth, @Valid @RequestBody AssessmentRequest request) {
        return assessments.update(id, auth.getName(), request);
    }

    @DeleteMapping("/assessments/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, Authentication auth) {
        assessments.delete(id, auth.getName());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/assessments/{id}/questions")
    public ResponseEntity<QuestionView> addQuestion(@PathVariable Long id, Authentication auth, @Valid @RequestBody QuestionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(assessments.addQuestion(id, auth.getName(), request));
    }

    @PutMapping("/questions/{id}")
    public QuestionView updateQuestion(@PathVariable Long id, Authentication auth, @Valid @RequestBody QuestionRequest request) {
        return assessments.updateQuestion(id, auth.getName(), request);
    }

    @DeleteMapping("/questions/{id}")
    public ResponseEntity<Void> deleteQuestion(@PathVariable Long id, Authentication auth) {
        assessments.deleteQuestion(id, auth.getName());
        return ResponseEntity.noContent().build();
    }

    /** Upload questions from .xlsx or .csv (see the template). */
    @PostMapping(value = "/assessments/{id}/questions/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportResult importQuestions(@PathVariable Long id, Authentication auth, @RequestPart("file") MultipartFile file) {
        return sheets.importQuestions(id, auth.getName(), file);
    }

    @GetMapping("/assessments/template")
    public ResponseEntity<byte[]> template() {
        return file(sheets.template(), "questions-template.xlsx");
    }

    @GetMapping("/assessments/{id}/results")
    public List<ResultRow> results(@PathVariable Long id, Authentication auth) { return assessments.results(id, auth.getName()); }

    @GetMapping("/assessments/{id}/results/export")
    public ResponseEntity<byte[]> export(@PathVariable Long id, Authentication auth) {
        return file(sheets.exportResults(id, auth.getName()), "marks-" + id + ".xlsx");
    }

    // ---------- learner ----------

    @GetMapping("/assessments/{id}")
    public LearnerAssessment learnerView(@PathVariable Long id, Authentication auth) { return attempts.learnerView(id, auth.getName()); }

    @GetMapping("/courses/{courseId}/exams")
    public List<LearnerAssessment> exams(@PathVariable Long courseId, Authentication auth) {
        return attempts.courseExams(courseId, auth.getName());
    }

    @PostMapping("/assessments/{id}/attempts")
    public AttemptView start(@PathVariable Long id, Authentication auth) { return attempts.start(id, auth.getName()); }

    @PostMapping("/attempts/{id}/submit")
    public AttemptResult submit(@PathVariable Long id, Authentication auth, @Valid @RequestBody SubmitRequest request) {
        return attempts.submit(id, auth.getName(), request);
    }

    @GetMapping("/attempts/{id}")
    public AttemptResult attempt(@PathVariable Long id, Authentication auth) { return attempts.get(id, auth.getName()); }

    @GetMapping("/assessments/{id}/attempts/mine")
    public List<AttemptResult> myAttempts(@PathVariable Long id, Authentication auth) { return attempts.mine(id, auth.getName()); }

    private static ResponseEntity<byte[]> file(byte[] bytes, String name) {
        return ResponseEntity.ok().contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .body(bytes);
    }
}
