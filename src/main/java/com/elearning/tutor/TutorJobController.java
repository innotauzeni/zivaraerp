package com.elearning.tutor;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import com.elearning.tenant.TenantContext;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@Tag(name = "Tutor requests", description = "Name-your-price tutoring: learners post requests, tutors make offers, the tutor pays a coin commission when chosen")
public class TutorJobController {
    private final TutorJobService service;

    public TutorJobController(TutorJobService service) {
        this.service = service;
    }

    /** The marketplace runs on the main site only. */
    @ModelAttribute
    void platformOnly() {
        if (!TenantContext.isDefault()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "The tutor marketplace is on the main site");
    }

    @PostMapping("/tutor-jobs")
    public TutorJobService.MyJob post(@Valid @RequestBody TutorJobService.JobRequest r, Authentication auth) { return service.post(auth.getName(), r); }

    @GetMapping("/tutor-jobs/mine")
    public List<TutorJobService.MyJob> mine(Authentication auth) { return service.mine(auth.getName()); }

    @PostMapping("/tutor-jobs/{id}/cancel")
    public TutorJobService.MyJob cancel(@PathVariable Long id, Authentication auth) { return service.cancel(auth.getName(), id); }

    @PostMapping("/tutor-jobs/{id}/offers/{offerId}/accept")
    public TutorJobService.MyJob accept(@PathVariable Long id, @PathVariable Long offerId, Authentication auth) { return service.accept(auth.getName(), id, offerId); }

    @GetMapping("/tutoring/board")
    public TutorJobService.Board board(@RequestParam(required = false) String subject, @RequestParam(required = false) String classLevel, Authentication auth) {
        return service.board(auth.getName(), subject, classLevel);
    }

    @PutMapping("/tutoring/board/{jobId}/offer")
    public TutorJobService.Board offer(@PathVariable Long jobId, @Valid @RequestBody TutorJobService.OfferRequest r, Authentication auth) {
        return service.offer(auth.getName(), jobId, r);
    }

    @PostMapping("/tutoring/offers/{id}/withdraw")
    public TutorJobService.Board withdraw(@PathVariable Long id, Authentication auth) { return service.withdraw(auth.getName(), id); }
}
