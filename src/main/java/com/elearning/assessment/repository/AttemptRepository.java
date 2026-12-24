package com.elearning.assessment.repository;

import com.elearning.assessment.entity.Attempt;
import com.elearning.assessment.entity.AttemptStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AttemptRepository extends JpaRepository<Attempt, Long> {

    List<Attempt> findByAssessmentIdAndUserIdOrderByStartedAtDesc(Long assessmentId, Long userId);

    Optional<Attempt> findFirstByAssessmentIdAndUserIdAndStatus(Long assessmentId, Long userId, AttemptStatus status);

    long countByAssessmentIdAndUserId(Long assessmentId, Long userId);

    boolean existsByAssessmentIdAndUserIdAndPassedTrue(Long assessmentId, Long userId);

    @Query("select max(a.percent) from Attempt a where a.assessment.id = :aid and a.user.id = :uid and a.status <> com.elearning.assessment.entity.AttemptStatus.IN_PROGRESS")
    Integer bestPercent(@Param("aid") Long assessmentId, @Param("uid") Long userId);

    /** Finished attempts with learners, newest first (results & export). */
    @Query("""
            select a from Attempt a join fetch a.user
            where a.assessment.id = :aid and a.status <> com.elearning.assessment.entity.AttemptStatus.IN_PROGRESS
            order by a.user.fullName, a.submittedAt desc
            """)
    List<Attempt> findFinished(@Param("aid") Long assessmentId);
}
