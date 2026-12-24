package com.elearning.reel.controller;

import com.elearning.reel.service.ReelService;
import com.elearning.reel.service.ReelService.LikeResult;
import com.elearning.reel.service.ReelService.ReelResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
@RequestMapping("/reels")
public class ReelController {
    private final ReelService reelService;

    /** Public feed (likedByMe filled when signed in). */
    @GetMapping
    public Page<ReelResponse> feed(@RequestParam(required = false) Long courseId, Authentication auth,
                                   @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "8") int size) {
        return reelService.feed(courseId, auth == null ? null : auth.getName(), PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 30)));
    }

    @GetMapping("/mine")
    @PreAuthorize("hasAuthority('reels.create')")
    public Page<ReelResponse> mine(Authentication auth, @RequestParam(defaultValue = "0") int page) {
        return reelService.mine(auth.getName(), PageRequest.of(Math.max(page, 0), 30));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('reels.create')")
    public ResponseEntity<ReelResponse> create(Authentication auth, @RequestPart("file") MultipartFile file,
                                               @RequestParam(required = false) String caption,
                                               @RequestParam(required = false) Long courseId,
                                               @RequestParam(required = false) Integer durationSeconds) {
        return ResponseEntity.status(HttpStatus.CREATED).body(reelService.create(auth.getName(), file, caption, courseId, durationSeconds));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, Authentication auth) {
        reelService.delete(id, auth.getName());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/like")
    public LikeResult like(@PathVariable Long id, Authentication auth) { return reelService.toggleLike(id, auth.getName()); }

    /** Public view counter. */
    @PostMapping("/{id}/view")
    public ResponseEntity<Void> view(@PathVariable Long id) {
        reelService.view(id);
        return ResponseEntity.noContent().build();
    }
}
