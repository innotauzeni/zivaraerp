package com.elearning.wishlist.service;

import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.course.dto.CourseResponse;
import com.elearning.course.entity.Course;
import com.elearning.course.entity.CourseStatus;
import com.elearning.course.service.CourseService;
import com.elearning.user.entity.User;
import com.elearning.user.repository.UserRepository;
import com.elearning.wishlist.entity.WishlistItem;
import com.elearning.wishlist.repository.WishlistRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class WishlistService {
    private final WishlistRepository repository;
    private final CourseService courseService;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public Page<CourseResponse> list(String email, Pageable pageable) {
        return courseService.toPage(repository.findCourses(userId(email), pageable));
    }

    @Transactional(readOnly = true)
    public List<Long> ids(String email) {
        return repository.courseIds(userId(email));
    }

    /** Idempotent. Only published courses can be saved. */
    @Transactional
    public List<Long> add(Long courseId, String email) {
        Course course = courseService.find(courseId);
        if (course.getStatus() != CourseStatus.PUBLISHED) throw new ResourceNotFoundException("Course not found");
        Long userId = userId(email);
        if (!repository.existsById(new WishlistItem.Key(userId, courseId))) {
            repository.save(new WishlistItem(userId, courseId));
        }
        return repository.courseIds(userId);
    }

    @Transactional
    public List<Long> remove(Long courseId, String email) {
        Long userId = userId(email);
        repository.remove(userId, courseId);
        return repository.courseIds(userId);
    }

    private Long userId(String email) {
        return userRepository.findByEmail(email).map(User::getId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
