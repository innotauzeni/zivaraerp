package com.elearning.enrollment.controller;

import com.elearning.enrollment.dto.EnrollmentDtos.*;
import com.elearning.enrollment.service.EnrollmentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class EnrollmentController {
    private final EnrollmentService enrollmentService;

    // ---------- student ----------

    @PostMapping("/courses/{courseId}/enroll")
    @PreAuthorize("hasAuthority('learning.view')")
    public ResponseEntity<EnrollmentResponse> enroll(@PathVariable Long courseId, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(enrollmentService.enroll(courseId, auth.getName()));
    }

    @DeleteMapping("/courses/{courseId}/enroll")
    @PreAuthorize("hasAuthority('learning.view')")
    public ResponseEntity<Void> unenroll(@PathVariable Long courseId, Authentication auth) {
        enrollmentService.unenroll(courseId, auth.getName());
        return ResponseEntity.noContent().build();
    }

    /** Is the signed-in user enrolled in this course, and how far are they? */
    @GetMapping("/courses/{courseId}/enrollment")
    public EnrollmentStatus status(@PathVariable Long courseId, Authentication auth) {
        return enrollmentService.status(courseId, auth.getName());
    }

    /** "My Learning": every course the signed-in user is enrolled in, most recently used first. */
    @GetMapping("/enrollments/me")
    @PreAuthorize("hasAuthority('learning.view')")
    public List<EnrollmentResponse> myLearning(Authentication auth) {
        return enrollmentService.myLearning(auth.getName());
    }

    @PutMapping("/lessons/{lessonId}/progress")
    public LessonProgressResponse progress(@PathVariable Long lessonId, Authentication auth,
                                           @Valid @RequestBody ProgressRequest request) {
        return enrollmentService.updateProgress(lessonId, auth.getName(), request);
    }

    // ---------- instructor / admin ----------

    @GetMapping("/courses/{courseId}/students")
    @PreAuthorize("hasAnyAuthority('courses.students','courses.manage_all')")
    public org.springframework.data.domain.Page<StudentResponse> students(@PathVariable Long courseId, Authentication auth,
                                                                          @RequestParam(required = false) String q,
                                                                          @RequestParam(defaultValue = "0") int page,
                                                                          @RequestParam(defaultValue = "20") int size) {
        return enrollmentService.students(courseId, auth.getName(), q, com.elearning.common.util.Paging.of(page, size));
    }

    @PostMapping("/courses/{courseId}/enrollments")
    @PreAuthorize("hasAuthority('courses.manage_all')")
    public ResponseEntity<EnrollmentResponse> grant(@PathVariable Long courseId,
                                                    @Valid @RequestBody GrantRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(enrollmentService.grant(courseId, request.userId()));
    }
}
