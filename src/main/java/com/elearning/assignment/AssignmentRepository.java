package com.elearning.assignment;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AssignmentRepository extends JpaRepository<Assignment, Long> {
    @Query("select a from Assignment a where a.course.id = :courseId order by coalesce(a.dueAt, a.createdAt), a.id")
    List<Assignment> forCourse(@Param("courseId") Long courseId);

    @Query("select a from Assignment a where a.course.id = :courseId and a.published = true order by coalesce(a.dueAt, a.createdAt), a.id")
    List<Assignment> publishedForCourse(@Param("courseId") Long courseId);

    @Query("select a from Assignment a join fetch a.course where a.published = true and a.course.id in :courseIds order by coalesce(a.dueAt, a.createdAt), a.id")
    List<Assignment> publishedForCourses(@Param("courseIds") List<Long> courseIds);

    @Query("select a from Assignment a join fetch a.course c where c.instructor.id = :instructorId order by a.createdAt desc")
    List<Assignment> forInstructor(@Param("instructorId") Long instructorId);
}
