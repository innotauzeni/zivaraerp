package com.elearning.course.repository;

import com.elearning.course.entity.Course;
import com.elearning.course.entity.CourseStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CourseRepository extends JpaRepository<Course, Long> {

    boolean existsByCategoryId(Long categoryId);

    boolean existsBySlug(String slug);

    long countByStatus(CourseStatus status);

    @Query("select count(distinct c.instructor.id) from Course c where c.status = com.elearning.course.entity.CourseStatus.PUBLISHED")
    long countPublishingInstructors();

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"category", "instructor"})
    List<Course> findByIdInAndStatus(java.util.Collection<Long> ids, CourseStatus status);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"category", "instructor"})
    List<Course> findByInstructorIdAndStatusOrderByCreatedAtDesc(Long instructorId, CourseStatus status);

    long countByInstructorIdAndStatus(Long instructorId, CourseStatus status);

    /** Admin list: any status (null = all), title search. */
    @Query(value = """
            select c from Course c
            join fetch c.category
            join fetch c.instructor
            where (:status is null or c.status = :status)
              and lower(c.title) like lower(concat('%', :q, '%'))
            """,
            countQuery = """
            select count(c) from Course c
            where (:status is null or c.status = :status)
              and lower(c.title) like lower(concat('%', :q, '%'))
            """)
    Page<Course> adminSearch(@Param("status") CourseStatus status, @Param("q") String q, Pageable pageable);

    @Query(value = """
            select c from Course c
            join fetch c.category
            join fetch c.instructor
            where c.status = :status
              and (:categoryId is null or c.category.id = :categoryId)
              and (:educationLevel is null or c.educationLevel = :educationLevel)
              and (:classLevel is null or c.classLevel = :classLevel)
              and lower(c.title) like lower(concat('%', :q, '%'))
            order by case when c.featuredUntil > CURRENT_TIMESTAMP then 0 else 1 end, c.createdAt desc
            """,
            countQuery = """
            select count(c) from Course c
            where c.status = :status
              and (:categoryId is null or c.category.id = :categoryId)
              and (:educationLevel is null or c.educationLevel = :educationLevel)
              and (:classLevel is null or c.classLevel = :classLevel)
              and lower(c.title) like lower(concat('%', :q, '%'))
            """)
    Page<Course> search(@Param("status") CourseStatus status,
                        @Param("categoryId") Long categoryId,
                        @Param("q") String q,
                        @Param("educationLevel") com.elearning.course.entity.EducationLevel educationLevel,
                        @Param("classLevel") String classLevel,
                        Pageable pageable);

    @Query(value = """
            select c from Course c
            join fetch c.category
            join fetch c.instructor
            where c.instructor.id = :instructorId
            """,
            countQuery = "select count(c) from Course c where c.instructor.id = :instructorId")
    Page<Course> findByInstructor(@Param("instructorId") Long instructorId, Pageable pageable);

    java.util.Optional<Course> findBySlug(String slug);
}
