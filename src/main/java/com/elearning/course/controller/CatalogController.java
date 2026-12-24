package com.elearning.course.controller;

import com.elearning.course.service.CatalogHomeService;
import com.elearning.course.service.CatalogHomeService.HomeResponse;
import com.elearning.course.service.CatalogHomeService.InstructorProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Public, unauthenticated catalog pages. */
@RestController
@RequiredArgsConstructor
public class CatalogController {
    private final CatalogHomeService homeService;

    /** Landing page: stats, popular, newest and a row per category. */
    @GetMapping("/catalog/home")
    public HomeResponse home() { return homeService.home(); }

    @GetMapping("/instructors/{id}")
    public InstructorProfile instructor(@PathVariable Long id) { return homeService.instructor(id); }
}
