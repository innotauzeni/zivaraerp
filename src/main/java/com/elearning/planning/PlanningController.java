package com.elearning.planning;

import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@Tag(name = "Lesson planning", description = "Detailed lesson plans (DLP) and schemes of work, with PDF export")
public class PlanningController {
    private final PlanningService service;
    private final PlanningPdf pdf;

    public PlanningController(PlanningService service, PlanningPdf pdf) {
        this.service = service;
        this.pdf = pdf;
    }

    @GetMapping("/lesson-plans")
    @PreAuthorize("hasAuthority('plans.create')")
    public Page<PlanningService.PlanView> mine(Authentication auth, @RequestParam(required = false) String q,
                                              @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return service.myPlans(auth.getName(), q, page, size);
    }

    @GetMapping("/lesson-plans/review")
    @PreAuthorize("hasAuthority('plans.review')")
    public Page<PlanningService.PlanView> all(@RequestParam(required = false) String status, @RequestParam(required = false) String q,
                                             @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return service.allPlans(status, q, page, size);
    }

    @PostMapping("/lesson-plans")
    @PreAuthorize("hasAuthority('plans.create')")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanningService.PlanView create(Authentication auth, @Valid @RequestBody PlanningService.PlanRequest r) {
        return service.createPlan(auth.getName(), r);
    }

    @GetMapping("/lesson-plans/{id}")
    public PlanningService.PlanView get(@PathVariable Long id, Authentication auth) {
        return service.getPlan(id, auth.getName());
    }

    @PutMapping("/lesson-plans/{id}")
    @PreAuthorize("hasAuthority('plans.create')")
    public PlanningService.PlanView update(@PathVariable Long id, Authentication auth, @Valid @RequestBody PlanningService.PlanRequest r) {
        return service.updatePlan(id, auth.getName(), r);
    }

    @PostMapping("/lesson-plans/{id}/duplicate")
    @PreAuthorize("hasAuthority('plans.create')")
    public PlanningService.PlanView duplicate(@PathVariable Long id, Authentication auth) {
        return service.duplicatePlan(id, auth.getName());
    }

    @DeleteMapping("/lesson-plans/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, Authentication auth) {
        service.deletePlan(id, auth.getName());
    }

    @PostMapping("/lesson-plans/{id}/review")
    @PreAuthorize("hasAuthority('plans.review')")
    public PlanningService.PlanView review(@PathVariable Long id, Authentication auth, @RequestBody Map<String, String> body) {
        return service.review(id, auth.getName(), body.get("comment"));
    }

    @GetMapping("/lesson-plans/{id}/pdf")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> planPdf(@PathVariable Long id, Authentication auth) {
        LessonPlan p = service.planForPdf(id, auth.getName());
        return file(pdf.lessonPlan(p), "lesson-plan-" + slug(p.getSubject() + "-" + p.getTopic()) + ".pdf");
    }

    @GetMapping("/schemes")
    @PreAuthorize("hasAuthority('plans.create')")
    public List<PlanningService.SchemeView> schemes(Authentication auth, @RequestParam(defaultValue = "false") boolean all) {
        return all ? service.allSchemes() : service.mySchemes(auth.getName());
    }

    @PostMapping("/schemes")
    @PreAuthorize("hasAuthority('plans.create')")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanningService.SchemeView createScheme(Authentication auth, @Valid @RequestBody PlanningService.SchemeRequest r) {
        return service.createScheme(auth.getName(), r);
    }

    @GetMapping("/schemes/{id}")
    public PlanningService.SchemeView scheme(@PathVariable Long id, Authentication auth) {
        return service.getScheme(id, auth.getName());
    }

    @PutMapping("/schemes/{id}")
    @PreAuthorize("hasAuthority('plans.create')")
    public PlanningService.SchemeView updateScheme(@PathVariable Long id, Authentication auth, @Valid @RequestBody PlanningService.SchemeRequest r) {
        return service.updateScheme(id, auth.getName(), r);
    }

    @DeleteMapping("/schemes/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteScheme(@PathVariable Long id, Authentication auth) {
        service.deleteScheme(id, auth.getName());
    }

    @GetMapping("/schemes/{id}/pdf")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> schemePdf(@PathVariable Long id, Authentication auth) {
        SchemeOfWork s = service.schemeForPdf(id, auth.getName());
        return file(pdf.scheme(s), "scheme-of-work-" + slug(s.getSubject() + "-term-" + s.getTerm() + "-" + s.getYear()) + ".pdf");
    }

    private static ResponseEntity<byte[]> file(byte[] bytes, String name) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(name).build().toString())
                .contentType(MediaType.APPLICATION_PDF).body(bytes);
    }

    private static String slug(String s) {
        return s.toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }
}
