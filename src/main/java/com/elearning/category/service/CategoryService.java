package com.elearning.category.service;

import com.elearning.category.dto.CategoryRequest;
import com.elearning.category.dto.CategoryResponse;
import com.elearning.category.entity.Category;
import com.elearning.category.repository.CategoryRepository;
import com.elearning.common.exception.ResourceNotFoundException;
import com.elearning.common.util.SlugUtils;
import com.elearning.course.repository.CourseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CategoryService {
    private final com.elearning.integration.webhook.Webhooks webhooks;
    private final CategoryRepository categoryRepository;
    private final CourseRepository courseRepository;

    @Transactional(readOnly = true)
    public List<CategoryResponse> list() {
        return categoryRepository.findAllByOrderByNameAsc().stream().map(CategoryResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public CategoryResponse get(Long id) {
        return CategoryResponse.from(find(id));
    }

    @Transactional
    public CategoryResponse create(CategoryRequest request) {
        String name = request.name().trim();
        if (categoryRepository.existsByNameIgnoreCase(name)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Category already exists");
        }
        Category category = new Category();
        category.setName(name);
        category.setDescription(request.description());
        category.setSlug(SlugUtils.unique(name, 120, categoryRepository::existsBySlug));
        CategoryResponse out = CategoryResponse.from(categoryRepository.save(category));
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.CategoryCreated, out.id(), null, out);
        return out;
    }

    @Transactional
    public CategoryResponse update(Long id, CategoryRequest request) {
        Category category = find(id);
        String name = request.name().trim();
        if (categoryRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Category already exists");
        }
        category.setName(name);
        category.setDescription(request.description());
        CategoryResponse out = CategoryResponse.from(category);
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.CategoryUpdated, out.id(), null, out);
        return out;
    }

    @Transactional
    public void delete(Long id) {
        Category category = find(id);
        if (courseRepository.existsByCategoryId(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Category still has courses");
        }
        webhooks.publish(com.elearning.integration.webhook.WebhookEvent.CategoryDeleted, category.getId(), null, com.elearning.integration.webhook.WebhookDocuments.deleted(category.getId(), category.getName()));
        categoryRepository.delete(category);
    }

    public Category find(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found"));
    }
}
