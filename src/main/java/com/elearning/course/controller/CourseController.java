package com.elearning.course.controller;

import com.elearning.course.dto.CourseRequest;
import com.elearning.course.dto.CourseResponse;
import com.elearning.course.service.CourseService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
@RequestMapping("/courses")
public class CourseController {
    private final CourseService courseService;

    @GetMapping
    public Page<CourseResponse> search(@RequestParam(required = false) Long categoryId,
                                       @RequestParam(required = false) String q,
                                       @RequestParam(required = false) com.elearning.course.entity.EducationLevel educationLevel,
                                       @RequestParam(required = false) String classLevel,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "12") int size) {
        return courseService.searchPublished(categoryId, q, educationLevel, classLevel, pageable(page, size));
    }

    @GetMapping("/admin")
    @PreAuthorize("hasAuthority('courses.manage_all')")
    public Page<CourseResponse> adminList(@RequestParam(required = false) com.elearning.course.entity.CourseStatus status,
                                          @RequestParam(required = false) String q,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        return courseService.adminSearch(status, q, pageable(page, size));
    }

    @GetMapping("/mine")
    @PreAuthorize("hasAuthority('courses.view_own')")
    public Page<CourseResponse> mine(Authentication auth,
                                     @RequestParam(defaultValue = "0") int page,
                                     @RequestParam(defaultValue = "12") int size) {
        return courseService.listMine(auth.getName(), pageable(page, size));
    }

    @GetMapping("/{id}")
    public CourseResponse get(@PathVariable Long id, Authentication auth) {
        return courseService.get(id, auth == null ? null : auth.getName());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('courses.create')")
    public ResponseEntity<CourseResponse> create(Authentication auth, @Valid @RequestBody CourseRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(courseService.create(auth.getName(), request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('courses.edit','courses.manage_all')")
    public CourseResponse update(@PathVariable Long id, Authentication auth, @Valid @RequestBody CourseRequest request) {
        return courseService.update(id, auth.getName(), request);
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAnyAuthority('courses.publish','courses.manage_all')")
    public CourseResponse publish(@PathVariable Long id, Authentication auth) {
        return courseService.setPublished(id, auth.getName(), true);
    }

    @PostMapping("/{id}/unpublish")
    @PreAuthorize("hasAnyAuthority('courses.publish','courses.manage_all')")
    public CourseResponse unpublish(@PathVariable Long id, Authentication auth) {
        return courseService.setPublished(id, auth.getName(), false);
    }

    @PostMapping(value = "/{id}/thumbnail", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyAuthority('courses.edit','courses.manage_all')")
    public CourseResponse thumbnail(@PathVariable Long id, Authentication auth,
                                    @RequestPart("file") MultipartFile file) {
        return courseService.uploadThumbnail(id, auth.getName(), file);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('courses.delete','courses.manage_all')")
    public ResponseEntity<Void> delete(@PathVariable Long id, Authentication auth) {
        courseService.delete(id, auth.getName());
        return ResponseEntity.noContent().build();
    }

    private static PageRequest pageable(int page, int size) {
        return PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 50),
                Sort.by(Sort.Direction.DESC, "createdAt"));
    }
}
