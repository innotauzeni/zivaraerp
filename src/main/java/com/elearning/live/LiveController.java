package com.elearning.live;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/live/sessions")
@Tag(name = "Live classes", description = "Schedule, join and run live whiteboard classes")
public class LiveController {
    private final LiveService service;

    public LiveController(LiveService service) {
        this.service = service;
    }

    @GetMapping
    public List<LiveService.SessionView> list(Authentication auth) { return service.list(auth.getName()); }

    @PostMapping
    @PreAuthorize("hasAuthority('live.host')")
    @ResponseStatus(HttpStatus.CREATED)
    public LiveService.SessionView create(Authentication auth, @Valid @RequestBody LiveService.SessionRequest r) { return service.create(auth.getName(), r); }

    @GetMapping("/{id}")
    public LiveService.SessionView get(@PathVariable Long id, Authentication auth) { return service.get(id, auth.getName()); }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('live.host')")
    public LiveService.SessionView update(@PathVariable Long id, Authentication auth, @Valid @RequestBody LiveService.SessionRequest r) {
        return service.update(id, auth.getName(), r);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('live.host')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, Authentication auth) { service.delete(id, auth.getName()); }

    @PostMapping("/{id}/start")
    @PreAuthorize("hasAuthority('live.host')")
    public LiveService.SessionView start(@PathVariable Long id, Authentication auth) { return service.start(id, auth.getName()); }

    @PostMapping("/{id}/end")
    @PreAuthorize("hasAuthority('live.host')")
    public LiveService.SessionView end(@PathVariable Long id, Authentication auth) { return service.end(id, auth.getName()); }

    @PostMapping("/{id}/ticket")
    public LiveService.Ticket ticket(@PathVariable Long id, Authentication auth) { return service.ticket(id, auth.getName()); }

    @PostMapping("/{id}/buy")
    public LiveService.SessionView buy(@PathVariable Long id, Authentication auth) { return service.buyTicket(id, auth.getName()); }

    @GetMapping("/{id}/attendance")
    public List<LiveService.Attendee> attendance(@PathVariable Long id, Authentication auth) { return service.attendance(id, auth.getName()); }
}
