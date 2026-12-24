package com.elearning.earnings.repository;

import com.elearning.earnings.entity.Payout;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

public interface PayoutRepository extends JpaRepository<Payout, Long> {

    @EntityGraph(attributePaths = "instructor")
    List<Payout> findByInstructorIdOrderByCreatedAtDesc(Long instructorId);

    @EntityGraph(attributePaths = "instructor")
    List<Payout> findAllByOrderByCreatedAtDesc();

    @Query("select coalesce(sum(p.amount), 0) from Payout p where p.instructor.id = :instructorId")
    BigDecimal sumByInstructor(@Param("instructorId") Long instructorId);
}
