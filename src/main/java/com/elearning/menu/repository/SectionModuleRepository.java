package com.elearning.menu.repository;

import com.elearning.menu.entity.SectionModule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SectionModuleRepository extends JpaRepository<SectionModule, Long> {
    List<SectionModule> findAllByOrderBySortOrderAsc();
}
