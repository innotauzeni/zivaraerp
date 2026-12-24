package com.elearning.menu.repository;

import com.elearning.menu.entity.SystemModule;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SystemModuleRepository extends JpaRepository<SystemModule, Long> {
    boolean existsBySlugname(String slugname);

    boolean existsBySlugnameAndIdNot(String slugname, Long id);

    boolean existsBySectionModuleId(Long sectionModuleId);
}
