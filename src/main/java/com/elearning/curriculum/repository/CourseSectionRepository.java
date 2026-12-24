package com.elearning.curriculum.repository;

import com.elearning.curriculum.entity.CourseSection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CourseSectionRepository extends JpaRepository<CourseSection, Long> {
    List<CourseSection> findByCourseIdOrderBySortOrderAsc(Long courseId);

    @Query("select coalesce(max(s.sortOrder), 0) from CourseSection s where s.course.id = :courseId")
    int maxSortOrder(@Param("courseId") Long courseId);
}
