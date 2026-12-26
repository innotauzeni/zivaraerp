package com.elearning.parent;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ParentLinkCodeRepository extends JpaRepository<ParentLinkCode, Long> {
    Optional<ParentLinkCode> findByCode(String code);

    @Modifying
    @Query("delete from ParentLinkCode c where c.student.id = :studentId and c.usedAt is null")
    int deleteUnused(@Param("studentId") Long studentId);
}
