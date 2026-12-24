package com.elearning.organization.repository;

import com.elearning.organization.entity.SeatLicense;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SeatLicenseRepository extends JpaRepository<SeatLicense, Long> {

    @EntityGraph(attributePaths = "course")
    List<SeatLicense> findByOrganizationIdOrderByCreatedAtAsc(Long organizationId);

    Optional<SeatLicense> findByOrganizationIdAndCourseId(Long organizationId, Long courseId);
}
