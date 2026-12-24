package com.elearning.organization.repository;

import com.elearning.organization.entity.Organization;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OrganizationRepository extends JpaRepository<Organization, Long> {
    boolean existsBySlug(String slug);

    List<Organization> findAllByOrderByNameAsc();
}
