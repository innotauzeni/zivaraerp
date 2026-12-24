package com.elearning.enrollment.repository;

import com.elearning.enrollment.entity.LessonProgress;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface LessonProgressRepository extends JpaRepository<LessonProgress, Long> {

    Optional<LessonProgress> findByEnrollmentIdAndLessonId(Long enrollmentId, Long lessonId);

    List<LessonProgress> findByEnrollmentId(Long enrollmentId);

    long countByEnrollmentIdAndCompletedTrue(Long enrollmentId);

    /** Total duration of the lessons a user has completed. */
    @Query("""
            select coalesce(sum(p.lesson.durationSeconds), 0) from LessonProgress p
            where p.enrollment.user.email = :email and p.completed = true
            """)
    long sumCompletedSeconds(@Param("email") String email);

    @Query("select count(p) from LessonProgress p where p.enrollment.user.email = :email and p.completed = true")
    long countCompletedByEmail(@Param("email") String email);

    /** Rows of [enrollmentId, completedCount]. */
    @Query("""
            select p.enrollment.id, count(p) from LessonProgress p
            where p.enrollment.id in :ids and p.completed = true
            group by p.enrollment.id
            """)
    List<Object[]> countCompletedByEnrollmentIds(@Param("ids") Collection<Long> enrollmentIds);
}
