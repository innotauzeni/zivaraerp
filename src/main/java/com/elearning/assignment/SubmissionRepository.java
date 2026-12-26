package com.elearning.assignment;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SubmissionRepository extends JpaRepository<Submission, Long> {
    Optional<Submission> findByAssignmentIdAndUserId(Long assignmentId, Long userId);

    @Query("select s from Submission s join fetch s.user where s.assignment.id = :assignmentId order by s.submittedAt")
    List<Submission> forAssignment(@Param("assignmentId") Long assignmentId);

    @Query("select s from Submission s where s.user.id = :userId and s.assignment.id in :assignmentIds")
    List<Submission> forUser(@Param("userId") Long userId, @Param("assignmentIds") Collection<Long> assignmentIds);

    @Query("select s from Submission s join fetch s.user where s.assignment.id in :assignmentIds")
    List<Submission> forAssignments(@Param("assignmentIds") Collection<Long> assignmentIds);

    @Query("select s from Submission s join fetch s.user join fetch s.assignment a join fetch a.course c where c.instructor.id = :instructorId and s.status = com.elearning.assignment.Submission.Status.SUBMITTED order by s.submittedAt")
    List<Submission> toGrade(@Param("instructorId") Long instructorId);

    @Query("select s.assignment.id, count(s), sum(case when s.status = com.elearning.assignment.Submission.Status.GRADED then 1 else 0 end) from Submission s where s.assignment.id in :ids group by s.assignment.id")
    List<Object[]> counts(@Param("ids") Collection<Long> ids);
}
