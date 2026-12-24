package com.elearning.review.repository;

import com.elearning.review.entity.CourseReview;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CourseReviewRepository extends JpaRepository<CourseReview, Long> {

    @EntityGraph(attributePaths = "user")
    Page<CourseReview> findByCourseIdOrderByCreatedAtDesc(Long courseId, Pageable pageable);

    @EntityGraph(attributePaths = "user")
    Page<CourseReview> findByCourseIdAndRatingOrderByCreatedAtDesc(Long courseId, int rating, Pageable pageable);

    Optional<CourseReview> findByCourseIdAndUserEmail(Long courseId, String email);

    /** Rows of [rating, count] for one course. */
    @Query("select r.rating, count(r) from CourseReview r where r.course.id = :courseId group by r.rating")
    List<Object[]> distribution(@Param("courseId") Long courseId);

    /** Rows of [courseId, average, count]. */
    @Query("select r.course.id, avg(r.rating), count(r) from CourseReview r where r.course.id in :ids group by r.course.id")
    List<Object[]> statsByCourseIds(@Param("ids") Collection<Long> courseIds);
}
