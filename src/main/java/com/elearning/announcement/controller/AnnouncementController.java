package com.elearning.announcement.controller;

import com.elearning.announcement.service.AnnouncementService;
import com.elearning.announcement.service.AnnouncementService.AnnouncementRequest;
import com.elearning.announcement.service.AnnouncementService.AnnouncementResponse;
import com.elearning.common.util.Paging;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class AnnouncementController {
    private final AnnouncementService announcements;

    @GetMapping("/courses/{courseId}/announcements")
    public Page<AnnouncementResponse> list(@PathVariable Long courseId, Authentication auth,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "10") int size) {
        return announcements.list(courseId, auth.getName(), Paging.of(page, size));
    }

    @PostMapping("/courses/{courseId}/announcements")
    public ResponseEntity<AnnouncementResponse> create(@PathVariable Long courseId, Authentication auth,
                                                       @Valid @RequestBody AnnouncementRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(announcements.create(courseId, auth.getName(), request));
    }

    @PutMapping("/announcements/{id}")
    public AnnouncementResponse update(@PathVariable Long id, Authentication auth, @Valid @RequestBody AnnouncementRequest request) {
        return announcements.update(id, auth.getName(), request);
    }

    @DeleteMapping("/announcements/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, Authentication auth) {
        announcements.delete(id, auth.getName());
        return ResponseEntity.noContent().build();
    }
}
