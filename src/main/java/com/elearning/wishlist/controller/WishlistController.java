package com.elearning.wishlist.controller;

import com.elearning.common.util.Paging;
import com.elearning.course.dto.CourseResponse;
import com.elearning.wishlist.service.WishlistService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** The signed-in user's saved courses. Add/remove return the ids now in the wishlist. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/wishlist")
public class WishlistController {
    private final WishlistService wishlist;

    @GetMapping
    public Page<CourseResponse> list(Authentication auth, @RequestParam(defaultValue = "0") int page,
                                     @RequestParam(defaultValue = "12") int size) {
        return wishlist.list(auth.getName(), Paging.of(page, size));
    }

    @GetMapping("/ids")
    public List<Long> ids(Authentication auth) {
        return wishlist.ids(auth.getName());
    }

    @PutMapping("/{courseId}")
    public List<Long> add(@PathVariable Long courseId, Authentication auth) {
        return wishlist.add(courseId, auth.getName());
    }

    @DeleteMapping("/{courseId}")
    public List<Long> remove(@PathVariable Long courseId, Authentication auth) {
        return wishlist.remove(courseId, auth.getName());
    }
}
