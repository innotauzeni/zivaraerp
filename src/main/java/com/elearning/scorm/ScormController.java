package com.elearning.scorm;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@RestController
@Tag(name = "SCORM", description = "SCORM 1.2 / 2004 packages: upload, launch, content and progress")
public class ScormController {
    private final ScormService service;
    private final ScormExportService exporter;

    public ScormController(ScormService service, ScormExportService exporter) {
        this.service = service;
        this.exporter = exporter;
    }

    /** Builds a SCORM 1.2 package of the whole course (for Moodle and other LMSs). */
    @GetMapping("/courses/{courseId}/scorm-export")
    public void export(@PathVariable Long courseId, Authentication auth, @org.springframework.web.bind.annotation.RequestParam(defaultValue = "false") boolean videos,
                       HttpServletResponse response) throws IOException {
        String name = exporter.fileName(courseId, auth.getName());
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition", "attachment; filename=\"" + name + "\"");
        exporter.write(courseId, auth.getName(), videos, response.getOutputStream());
    }

    @PostMapping(value = "/lessons/{lessonId}/scorm", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ScormService.PackageInfo upload(@PathVariable Long lessonId, Authentication auth, @RequestPart("file") MultipartFile file) {
        return service.upload(lessonId, auth.getName(), file);
    }

    @GetMapping("/lessons/{lessonId}/scorm")
    public ScormService.PackageInfo info(@PathVariable Long lessonId, Authentication auth) {
        return service.info(lessonId, auth.getName());
    }

    @DeleteMapping("/lessons/{lessonId}/scorm")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void remove(@PathVariable Long lessonId, Authentication auth) {
        service.remove(lessonId, auth.getName());
    }

    @GetMapping("/lessons/{lessonId}/scorm/launch")
    public ScormService.Launch launch(@PathVariable Long lessonId, Authentication auth,
                                      @org.springframework.web.bind.annotation.RequestParam(required = false) String base) {
        return service.launch(lessonId, auth.getName(), base);
    }

    @GetMapping("/lessons/{lessonId}/scorm/status")
    public Map<String, Object> status(@PathVariable Long lessonId, Authentication auth) {
        return service.status(lessonId, auth.getName());
    }

    @PostMapping("/lessons/{lessonId}/scorm/commit")
    public ScormService.CommitResult commit(@PathVariable Long lessonId, Authentication auth, @RequestBody Map<String, Object> body) {
        return service.commit(lessonId, auth.getName(), body);
    }

    /** Files of the package, e.g. /scorm/12/{token}/index.html and everything it loads relative to it. */
    @GetMapping("/scorm/{lessonId}/{token}/**")
    public void file(@PathVariable Long lessonId, @PathVariable String token, HttpServletRequest request, HttpServletResponse response) throws IOException {
        String uri = request.getRequestURI().substring(request.getContextPath().length());
        String marker = "/scorm/" + lessonId + "/" + token + "/";
        int at = uri.indexOf(marker);
        String path = at < 0 ? "" : uri.substring(at + marker.length());
        ScormService.Served f = service.open(lessonId, token, path);
        response.setContentType(f.contentType());
        response.setHeader("Cache-Control", "private, max-age=3600");
        response.setHeader("X-Content-Type-Options", "nosniff");
        try (InputStream in = f.body()) {
            in.transferTo(response.getOutputStream());
        }
    }
}
