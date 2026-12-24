package com.elearning.assessment.repository;

import com.elearning.assessment.entity.Assessment;
import com.elearning.assessment.entity.AssessmentType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AssessmentRepository extends JpaRepository<Assessment, Long> {

    List<Assessment> findByCourseIdOrderByTypeAscCreatedAtAsc(Long courseId);

    List<Assessment> findByCourseIdAndTypeAndPublishedTrue(Long courseId, AssessmentType type);

    Optional<Assessment> findByLessonId(Long lessonId);

    @Query("select a from Assessment a where a.lesson.id in :lessonIds")
    List<Assessment> findByLessonIds(@Param("lessonIds") Collection<Long> lessonIds);

    @Query("""
            select a from Assessment a join fetch a.course c
            where c.instructor.id = :instructorId order by c.title, a.type, a.createdAt
            """)
    List<Assessment> findByInstructor(@Param("instructorId") Long instructorId);

    @Query("select a from Assessment a join fetch a.course c order by c.title, a.type, a.createdAt")
    List<Assessment> findAllWithCourse();

    @Query("select count(q) from Question q where q.assessment.id = :id")
    long countQuestions(@Param("id") Long assessmentId);
}
