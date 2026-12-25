package com.elearning.tenant;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.elearning.course.repository.CourseRepository;
import com.elearning.user.repository.UserRepository;

/** Plan limits set by the platform for each school (no limit when empty). */
@Component
public class TenantLimits {
    private final UserRepository users;
    private final CourseRepository courses;

    public TenantLimits(UserRepository users, CourseRepository courses) {
        this.users = users;
        this.courses = courses;
    }

    public void checkUsers() {
        Integer max = TenantContext.current().maxUsers();
        if (max != null && users.count() >= max) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This school has reached its plan limit of " + max + " users. Please contact the platform administrator.");
        }
    }

    public void checkCourses() {
        Integer max = TenantContext.current().maxCourses();
        if (max != null && courses.count() >= max) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This school has reached its plan limit of " + max + " courses. Please contact the platform administrator.");
        }
    }
}
