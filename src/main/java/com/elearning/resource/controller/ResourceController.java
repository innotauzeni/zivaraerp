package com.elearning.resource.controller;

import com.elearning.resource.service.ResourceService;
import com.elearning.resource.service.ResourceService.DownloadLink;
import com.elearning.resource.service.ResourceService.ResourceView;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
public class ResourceController {
    private final ResourceService resourceService;

    @PostMapping(value = "/lessons/{lessonId}/resources", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ResourceView> upload(@PathVariable Long lessonId, Authentication auth,
                                               @RequestPart("file") MultipartFile file,
                                               @RequestParam(required = false) String title) {
        return ResponseEntity.status(HttpStatus.CREATED).body(resourceService.upload(lessonId, auth.getName(), file, title));
    }

    @DeleteMapping("/resources/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, Authentication auth) {
        resourceService.delete(id, auth.getName());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/resources/{id}/link")
    public DownloadLink link(@PathVariable Long id, Authentication auth) {
        return resourceService.link(id, auth == null ? null : auth.getName());
    }
}
