package com.elearning.auth.repository;

import com.elearning.auth.entity.LoginEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

public interface LoginEventRepository extends JpaRepository<LoginEvent, Long> {

    Page<LoginEvent> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    @Query("select count(e) from LoginEvent e where e.email = :email and e.success = false and e.createdAt > :since")
    long countFailuresSince(@Param("email") String email, @Param("since") LocalDateTime since);

    @Query("select max(e.createdAt) from LoginEvent e where e.email = :email and e.success = true")
    LocalDateTime lastSuccess(@Param("email") String email);
}
