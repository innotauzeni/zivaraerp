package com.elearning.review.controller;

import com.elearning.review.service.ReviewService;
import com.elearning.review.service.ReviewService.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class ReviewController {
    private final ReviewService reviewService;

    /** Public list; ?rating=5 filters by stars. */
    @GetMapping("/courses/{courseId}/reviews")
    public Page<ReviewResponse> list(@PathVariable Long courseId, @RequestParam(required = false) Integer rating,
                                     @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        return reviewService.list(courseId, rating, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 50)));
    }

    /** Public: average, count, star distribution (+ the caller's review when signed in). */
    @GetMapping("/courses/{courseId}/reviews/summary")
    public ReviewSummary summary(@PathVariable Long courseId, Authentication auth) {
        return reviewService.summary(courseId, auth == null ? null : auth.getName());
    }

    @PutMapping("/courses/{courseId}/reviews/mine")
    public ReviewResponse upsert(@PathVariable Long courseId, Authentication auth, @Valid @RequestBody ReviewRequest request) {
        return reviewService.upsert(courseId, auth.getName(), request);
    }

    @DeleteMapping("/courses/{courseId}/reviews/mine")
    public ResponseEntity<Void> deleteMine(@PathVariable Long courseId, Authentication auth) {
        reviewService.deleteMine(courseId, auth.getName());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/reviews/{id}/reply")
    public ReviewResponse reply(@PathVariable Long id, Authentication auth, @Valid @RequestBody ReplyRequest request) {
        return reviewService.reply(id, auth.getName(), request.reply());
    }

    @DeleteMapping("/reviews/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        reviewService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
