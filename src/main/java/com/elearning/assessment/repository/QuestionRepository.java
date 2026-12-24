package com.elearning.assessment.repository;

import com.elearning.assessment.entity.Question;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface QuestionRepository extends JpaRepository<Question, Long> {
    @Query("select coalesce(max(q.sortOrder), 0) from Question q where q.assessment.id = :id")
    int maxSortOrder(@Param("id") Long assessmentId);
}
