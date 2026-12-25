package com.elearning.curriculum.controller;

import com.elearning.curriculum.dto.CurriculumDtos.*;
import com.elearning.curriculum.service.CurriculumService;
import com.elearning.storage.DirectUpload;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
public class CurriculumController {
    private static final String CAN_EDIT = "hasAnyAuthority('courses.edit','courses.manage_all')";

    private final CurriculumService curriculumService;

    @GetMapping("/courses/{courseId}/curriculum")
    public CurriculumResponse curriculum(@PathVariable Long courseId, Authentication auth) {
        return curriculumService.get(courseId, auth == null ? null : auth.getName());
    }

    // ---------- sections ----------

    @PostMapping("/courses/{courseId}/sections")
    @PreAuthorize(CAN_EDIT)
    public ResponseEntity<SectionResponse> addSection(@PathVariable Long courseId, Authentication auth,
                                                      @Valid @RequestBody SectionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(curriculumService.addSection(courseId, auth.getName(), request));
    }

    @PutMapping("/courses/{courseId}/sections/order")
    @PreAuthorize(CAN_EDIT)
    public ResponseEntity<Void> reorderSections(@PathVariable Long courseId, Authentication auth,
                                                @Valid @RequestBody ReorderRequest request) {
        curriculumService.reorderSections(courseId, auth.getName(), request.ids());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/sections/{id}")
    @PreAuthorize(CAN_EDIT)
    public SectionResponse updateSection(@PathVariable Long id, Authentication auth,
                                         @Valid @RequestBody SectionRequest request) {
        return curriculumService.updateSection(id, auth.getName(), request);
    }

    @DeleteMapping("/sections/{id}")
    @PreAuthorize(CAN_EDIT)
    public ResponseEntity<Void> deleteSection(@PathVariable Long id, Authentication auth) {
        curriculumService.deleteSection(id, auth.getName());
        return ResponseEntity.noContent().build();
    }

    // ---------- lessons ----------

    @PostMapping("/sections/{sectionId}/lessons")
    @PreAuthorize(CAN_EDIT)
    public ResponseEntity<LessonResponse> addLesson(@PathVariable Long sectionId, Authentication auth,
                                                    @Valid @RequestBody LessonRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(curriculumService.addLesson(sectionId, auth.getName(), request));
    }

    @PutMapping("/sections/{sectionId}/lessons/order")
    @PreAuthorize(CAN_EDIT)
    public ResponseEntity<Void> reorderLessons(@PathVariable Long sectionId, Authentication auth,
                                               @Valid @RequestBody ReorderRequest request) {
        curriculumService.reorderLessons(sectionId, auth.getName(), request.ids());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/lessons/{id}")
    @PreAuthorize(CAN_EDIT)
    public LessonResponse updateLesson(@PathVariable Long id, Authentication auth,
                                       @Valid @RequestBody LessonRequest request) {
        return curriculumService.updateLesson(id, auth.getName(), request);
    }

    @DeleteMapping("/lessons/{id}")
    @PreAuthorize(CAN_EDIT)
    public ResponseEntity<Void> deleteLesson(@PathVariable Long id, Authentication auth) {
        curriculumService.deleteLesson(id, auth.getName());
        return ResponseEntity.noContent().build();
    }

    // ---------- lesson video ----------

    @PostMapping(value = "/lessons/{id}/video", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(CAN_EDIT)
    public LessonResponse uploadVideo(@PathVariable Long id, Authentication auth,
                                      @RequestPart("file") MultipartFile file,
                                      @RequestParam(required = false) Integer durationSeconds) {
        return curriculumService.uploadVideo(id, auth.getName(), file, durationSeconds);
    }

    @PostMapping("/lessons/{id}/video/upload-url")
    @PreAuthorize(CAN_EDIT)
    public DirectUpload createVideoUpload(@PathVariable Long id, Authentication auth,
                                          @Valid @RequestBody VideoUploadRequest request) {
        return curriculumService.createVideoUpload(id, auth.getName(), request);
    }

    @PostMapping("/lessons/{id}/video/confirm")
    @PreAuthorize(CAN_EDIT)
    public LessonResponse confirmVideo(@PathVariable Long id, Authentication auth,
                                       @Valid @RequestBody VideoConfirmRequest request) {
        return curriculumService.confirmVideo(id, auth.getName(), request);
    }

    @PostMapping(value = "/lessons/{id}/captions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(CAN_EDIT)
    public LessonResponse uploadCaptions(@PathVariable Long id, Authentication auth, @RequestPart("file") MultipartFile file) {
        return curriculumService.uploadCaptions(id, auth.getName(), file);
    }

    @DeleteMapping("/lessons/{id}/captions")
    @PreAuthorize(CAN_EDIT)
    public LessonResponse removeCaptions(@PathVariable Long id, Authentication auth) {
        return curriculumService.removeCaptions(id, auth.getName());
    }

    @DeleteMapping("/lessons/{id}/video")
    @PreAuthorize(CAN_EDIT)
    public LessonResponse removeVideo(@PathVariable Long id, Authentication auth) {
        return curriculumService.removeVideo(id, auth.getName());
    }
}
