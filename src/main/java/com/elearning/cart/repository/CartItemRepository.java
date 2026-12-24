package com.elearning.cart.repository;

import com.elearning.cart.entity.CartItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CartItemRepository extends JpaRepository<CartItem, Long> {

    @Query("""
            select ci from CartItem ci
            join fetch ci.course c
            join fetch c.instructor
            where ci.user.id = :userId
            order by ci.createdAt
            """)
    List<CartItem> findByUserId(@Param("userId") Long userId);

    boolean existsByUserIdAndCourseId(Long userId, Long courseId);

    Optional<CartItem> findByUserIdAndCourseId(Long userId, Long courseId);

    @Modifying
    @Query("delete from CartItem ci where ci.user.id = :userId and ci.course.id in :courseIds")
    int deleteByUserIdAndCourseIds(@Param("userId") Long userId, @Param("courseIds") Collection<Long> courseIds);

    @Modifying
    @Query("delete from CartItem ci where ci.user.id = :userId")
    int deleteAllByUserId(@Param("userId") Long userId);
}
