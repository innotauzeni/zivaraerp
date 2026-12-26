package com.elearning.planning;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LessonPlanRepository extends JpaRepository<LessonPlan, Long> {
    @Query("select p from LessonPlan p where p.teacher.id = :teacherId and (:q is null or lower(p.topic) like :q or lower(p.subject) like :q) order by p.lessonDate desc nulls last, p.id desc")
    Page<LessonPlan> mine(@Param("teacherId") Long teacherId, @Param("q") String q, Pageable pageable);

    @Query("select p from LessonPlan p join fetch p.teacher t where (:status is null or p.status = :status) and (:q is null or lower(p.topic) like :q or lower(p.subject) like :q or lower(t.fullName) like :q) order by p.updatedAt desc")
    Page<LessonPlan> all(@Param("status") String status, @Param("q") String q, Pageable pageable);

    List<LessonPlan> findBySchemeIdOrderBySchemeWeekAscLessonDateAsc(Long schemeId);
}
