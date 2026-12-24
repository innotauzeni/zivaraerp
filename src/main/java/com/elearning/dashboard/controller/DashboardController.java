package com.elearning.dashboard.controller;

import com.elearning.dashboard.dto.DashboardDtos.AdminDashboard;
import com.elearning.dashboard.dto.DashboardDtos.InstructorDashboard;
import com.elearning.dashboard.dto.DashboardDtos.LearnerDashboard;
import com.elearning.dashboard.service.DashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/dashboard")
public class DashboardController {
    private final DashboardService dashboardService;

    @GetMapping("/learner")
    @PreAuthorize("hasAuthority('learning.view')")
    public LearnerDashboard learner(Authentication auth) {
        return dashboardService.learner(auth.getName());
    }

    @GetMapping("/instructor")
    @PreAuthorize("hasAuthority('earnings.view_own')")
    public InstructorDashboard instructor(Authentication auth) {
        return dashboardService.instructor(auth.getName());
    }

    @GetMapping("/admin")
    @PreAuthorize("hasAuthority('reports.view')")
    public AdminDashboard admin() {
        return dashboardService.admin();
    }
}
