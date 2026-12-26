package com.elearning.kids;

import java.util.Map;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@Tag(name = "Kids zone & learner stage", description = "Stars, levels and the learner's education stage (ECD to tertiary)")
public class KidsController {
    private final KidsService service;

    public KidsController(KidsService service) {
        this.service = service;
    }

    @GetMapping("/kids/me")
    public KidsService.Stars me(Authentication auth) {
        return service.me(auth.getName());
    }

    /** A finished game reports 1–5 stars. */
    @PostMapping("/kids/stars")
    public KidsService.Stars stars(Authentication auth, @RequestBody Map<String, Object> body) {
        int stars = body.get("stars") instanceof Number n ? n.intValue() : 0;
        return service.awardFromGame(auth.getName(), stars, String.valueOf(body.getOrDefault("game", "play")));
    }

    @GetMapping("/account/learning-profile")
    public KidsService.LearningProfile profile(Authentication auth) {
        return service.profile(auth.getName());
    }

    @PutMapping("/account/learning-profile")
    public KidsService.LearningProfile setProfile(Authentication auth, @RequestBody Map<String, String> body) {
        return service.setProfile(auth.getName(), body.get("educationLevel"));
    }
}
