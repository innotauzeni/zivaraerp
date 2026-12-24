package com.elearning.auth.repository;

import com.elearning.auth.entity.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /** Signed-in devices: refresh tokens that are neither revoked nor expired. */
    @Query("select t from RefreshToken t where t.user.id = :userId and t.revoked = false and t.expiresAt > :now order by t.createdAt desc")
    java.util.List<RefreshToken> findActive(@Param("userId") Long userId, @Param("now") java.time.LocalDateTime now);

    Optional<RefreshToken> findByIdAndUserId(Long id, Long userId);

    @Modifying
    @Query("update RefreshToken t set t.revoked = true where t.user.id = :userId and t.revoked = false")
    int revokeAllForUser(@Param("userId") Long userId);
}
