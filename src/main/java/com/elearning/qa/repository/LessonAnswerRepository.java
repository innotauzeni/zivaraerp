package com.elearning.qa.repository;

import com.elearning.qa.entity.LessonAnswer;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LessonAnswerRepository extends JpaRepository<LessonAnswer, Long> {
    @EntityGraph(attributePaths = "user")
    List<LessonAnswer> findByQuestionIdOrderByByInstructorDescCreatedAtAsc(Long questionId);

    boolean existsByQuestionIdAndByInstructorTrue(Long questionId);
}
