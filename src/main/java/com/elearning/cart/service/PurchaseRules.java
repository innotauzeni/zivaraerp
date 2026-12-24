package com.elearning.cart.service;

import com.elearning.course.entity.Course;
import com.elearning.course.entity.CourseStatus;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

/** Checks shared by "add to cart" and checkout. */
@Component
@RequiredArgsConstructor
public class PurchaseRules {
    private final EnrollmentRepository enrollmentRepository;

    public void requirePurchasable(User buyer, Course course) {
        String title = "'" + course.getTitle() + "'";
        if (course.getStatus() != CourseStatus.PUBLISHED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, title + " is not available");
        }
        if (course.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, title + " is free; enroll directly");
        }
        if (course.getInstructor().getId().equals(buyer.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot buy your own course " + title);
        }
        if (enrollmentRepository.hasActiveAccess(buyer.getId(), course.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You are already enrolled in " + title);
        }
    }
}
