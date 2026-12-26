package com.elearning.interactive;

import java.util.Map;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import io.swagger.v3.oas.annotations.tags.Tag;
import tools.jackson.databind.JsonNode;

@RestController
@Tag(name = "Interactive activities", description = "Build slides and questions inside Zivara, graded on the server; export as SCORM; per-lesson results")
public class InteractiveController {
    private final InteractiveService service;
    private final ContentReportService reports;

    public InteractiveController(InteractiveService service, ContentReportService reports) {
        this.service = service;
        this.reports = reports;
    }

    @GetMapping("/lessons/{id}/interactive")
    public InteractiveService.View get(@PathVariable Long id, Authentication auth) {
        return service.get(id, auth == null || auth instanceof AnonymousAuthenticationToken ? null : auth.getName());
    }

    @PutMapping("/lessons/{id}/interactive")
    public InteractiveService.View save(@PathVariable Long id, @RequestBody JsonNode body, Authentication auth) { return service.save(id, auth.getName(), body); }

    @PostMapping("/lessons/{id}/interactive/media")
    public Map<String, String> media(@PathVariable Long id, @RequestParam("file") MultipartFile file, Authentication auth) { return service.media(id, auth.getName(), file); }

    @PostMapping("/lessons/{id}/interactive/check")
    public InteractiveService.SlideResult check(@PathVariable Long id, @RequestBody JsonNode body, Authentication auth) {
        return service.check(id, auth.getName(), body.path("slideId").asString(""), body.get("answer"));
    }

    @PostMapping("/lessons/{id}/interactive/submit")
    public InteractiveService.Result submit(@PathVariable Long id, @RequestBody JsonNode body, Authentication auth) {
        JsonNode d = body.get("durationSeconds");
        return service.submit(id, auth.getName(), body.get("answers"), d == null || !d.isNumber() ? null : d.asInt());
    }

    @GetMapping("/lessons/{id}/interactive/scorm")
    public ResponseEntity<byte[]> export(@PathVariable Long id, Authentication auth) {
        byte[] zip = service.exportScorm(id, auth.getName());
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("activity-" + id + "-scorm12.zip").build().toString())
                .body(zip);
    }

    @GetMapping("/lessons/{id}/report")
    public ContentReportService.Report report(@PathVariable Long id, Authentication auth) { return reports.report(id, auth.getName()); }
}
