package com.elearning.assignment;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.elearning.user.repository.UserRepository;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@Tag(name = "Assignments & grades", description = "Homework, submissions, marking, gradebook and report cards")
public class AssignmentController {
    private final AssignmentService assignments;
    private final GradebookService gradebook;
    private final UserRepository users;

    public AssignmentController(AssignmentService assignments, GradebookService gradebook, UserRepository users) {
        this.assignments = assignments;
        this.gradebook = gradebook;
        this.users = users;
    }

    @GetMapping("/courses/{courseId}/assignments")
    public List<AssignmentService.AssignmentView> list(@PathVariable Long courseId, Authentication auth) {
        return assignments.list(courseId, auth.getName());
    }

    @PostMapping("/courses/{courseId}/assignments")
    @ResponseStatus(HttpStatus.CREATED)
    public AssignmentService.AssignmentView create(@PathVariable Long courseId, Authentication auth, @Valid @RequestBody AssignmentService.AssignmentRequest r) {
        return assignments.create(courseId, auth.getName(), r);
    }

    @GetMapping("/assignments/{id}")
    public AssignmentService.AssignmentView get(@PathVariable Long id, Authentication auth) {
        return assignments.get(id, auth.getName());
    }

    @PutMapping("/assignments/{id}")
    public AssignmentService.AssignmentView update(@PathVariable Long id, Authentication auth, @Valid @RequestBody AssignmentService.AssignmentRequest r) {
        return assignments.update(id, auth.getName(), r);
    }

    @DeleteMapping("/assignments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, Authentication auth) {
        assignments.delete(id, auth.getName());
    }

    @PostMapping(value = "/assignments/{id}/attachment", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AssignmentService.AssignmentView attach(@PathVariable Long id, Authentication auth, @RequestPart("file") MultipartFile file) {
        return assignments.uploadAttachment(id, auth.getName(), file);
    }

    @DeleteMapping("/assignments/{id}/attachment")
    public AssignmentService.AssignmentView detach(@PathVariable Long id, Authentication auth) {
        return assignments.removeAttachment(id, auth.getName());
    }

    @PostMapping(value = "/assignments/{id}/submit", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AssignmentService.SubmissionView submit(@PathVariable Long id, Authentication auth,
                                                   @RequestParam(value = "body", required = false) String body,
                                                   @RequestPart(value = "file", required = false) MultipartFile file) {
        return assignments.submit(id, auth.getName(), body, file);
    }

    @GetMapping("/assignments/{id}/submissions")
    public AssignmentService.Roster roster(@PathVariable Long id, Authentication auth) {
        return assignments.roster(id, auth.getName());
    }

    @PutMapping("/submissions/{id}/grade")
    public AssignmentService.SubmissionView grade(@PathVariable Long id, Authentication auth, @Valid @RequestBody AssignmentService.GradeRequest r) {
        return assignments.grade(id, auth.getName(), r);
    }

    @GetMapping("/me/assignments")
    public List<AssignmentService.AssignmentView> mine(Authentication auth) {
        return assignments.mine(auth.getName());
    }

    @GetMapping("/instructor/grading")
    public List<AssignmentService.SubmissionView> toGrade(Authentication auth) {
        return assignments.toGrade(auth.getName());
    }

    @GetMapping("/courses/{courseId}/gradebook")
    public GradebookService.CourseGradebook gradebook(@PathVariable Long courseId, Authentication auth) {
        return gradebook.course(courseId, auth.getName());
    }

    @GetMapping("/courses/{courseId}/gradebook.csv")
    public ResponseEntity<byte[]> gradebookCsv(@PathVariable Long courseId, Authentication auth) {
        byte[] csv = gradebook.csv(courseId, auth.getName()).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("gradebook-course-" + courseId + ".csv").build().toString())
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv);
    }

    @GetMapping("/me/grades")
    public List<GradebookService.CourseReport> myGrades(Authentication auth) {
        Long id = users.findByEmail(auth.getName()).orElseThrow().getId();
        return gradebook.student(id);
    }
}
