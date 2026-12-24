package com.elearning.coupon.repository;

import com.elearning.coupon.entity.Coupon;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CouponRepository extends JpaRepository<Coupon, Long> {

    @EntityGraph(attributePaths = {"course", "instructor"})
    Optional<Coupon> findByCode(String code);

    boolean existsByCode(String code);

    @EntityGraph(attributePaths = {"course", "instructor"})
    List<Coupon> findByInstructorIdOrderByCreatedAtDesc(Long instructorId);

    @EntityGraph(attributePaths = {"course", "instructor"})
    List<Coupon> findAllByOrderByCreatedAtDesc();

    @Modifying
    @Query("update Coupon c set c.redemptions = c.redemptions + 1 where c.code = :code")
    int incrementRedemptions(@Param("code") String code);
}
