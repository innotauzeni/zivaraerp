package com.elearning.category.repository;

import com.elearning.category.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CategoryRepository extends JpaRepository<Category, Long> {
    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    boolean existsBySlug(String slug);

    List<Category> findAllByOrderByNameAsc();

    java.util.Optional<Category> findFirstByNameIgnoreCase(String name);
}
