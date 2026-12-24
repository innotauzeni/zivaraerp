package com.elearning.organization.repository;

import com.elearning.organization.entity.SeatAssignment;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SeatAssignmentRepository extends JpaRepository<SeatAssignment, Long> {

    long countByLicenseId(Long licenseId);

    @EntityGraph(attributePaths = "user")
    List<SeatAssignment> findByLicenseId(Long licenseId);

    Optional<SeatAssignment> findByLicenseIdAndUserId(Long licenseId, Long userId);

    @Query("select a from SeatAssignment a join fetch a.license l join fetch l.course where l.organization.id = :orgId and a.user.id = :userId")
    List<SeatAssignment> findByOrganizationAndUser(@Param("orgId") Long orgId, @Param("userId") Long userId);
}
