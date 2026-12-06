package com.ecommerce.productservice.service;

import com.ecommerce.productservice.domain.Category;
import com.ecommerce.productservice.dto.CategoryResponse;
import com.ecommerce.productservice.dto.CreateCategoryRequest;
import com.ecommerce.productservice.exception.CategoryNotFoundException;
import com.ecommerce.productservice.exception.DuplicateSlugException;
import com.ecommerce.productservice.exception.ForbiddenException;
import com.ecommerce.productservice.exception.InvalidCategoryException;
import com.ecommerce.productservice.repository.CategoryRepository;
import com.ecommerce.productservice.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static com.ecommerce.productservice.web.UserHeaders.ROLE_ADMIN;

@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;

    public CategoryService(CategoryRepository categoryRepository, ProductRepository productRepository) {
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
    }

    @Transactional
    public CategoryResponse create(CreateCategoryRequest request, String role) {
        if (!ROLE_ADMIN.equals(role)) {
            throw new ForbiddenException("Doar administratorii pot crea categorii");
        }

        String slug = toSlug(StringUtils.hasText(request.slug()) ? request.slug() : request.name());
        if (categoryRepository.existsBySlug(slug)) {
            throw new DuplicateSlugException(slug);
        }

        Category parent = null;
        if (request.parentId() != null) {
            parent = categoryRepository.findById(request.parentId())
                    .orElseThrow(() -> new CategoryNotFoundException(request.parentId()));

            if (productRepository.existsByCategoryId(parent.getId())) {
                throw new InvalidCategoryException(
                        "Categoria '" + parent.getName() + "' contine deja produse si nu poate avea subcategorii");
            }
        }

        Category saved = categoryRepository.save(new Category(request.name().trim(), slug, parent));
        return CategoryResponse.from(saved, true);
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> listAll() {
        return categoryRepository.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> listRoots() {
        return categoryRepository.findByParentIsNullOrderByNameAsc().stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> listChildren(UUID parentId) {
        if (!categoryRepository.existsById(parentId)) {
            throw new CategoryNotFoundException(parentId);
        }
        return categoryRepository.findByParentIdOrderByNameAsc(parentId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public CategoryResponse getBySlug(String slug) {
        Category category = categoryRepository.findBySlug(slug)
                .orElseThrow(() -> new CategoryNotFoundException(slug));
        return toResponse(category);
    }

    /**
     * Regula de domeniu: un produs poate fi atasat doar unei categorii frunza (fara subcategorii).
     */
    @Transactional(readOnly = true)
    public Category requireLeafCategory(UUID categoryId) {
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));

        if (categoryRepository.existsByParentId(categoryId)) {
            throw new InvalidCategoryException(
                    "Produsul trebuie asociat unei subcategorii finale (frunza), nu categoriei '" + category.getName() + "'");
        }
        return category;
    }

    private CategoryResponse toResponse(Category category) {
        boolean isLeaf = !categoryRepository.existsByParentId(category.getId());
        return CategoryResponse.from(category, isLeaf);
    }

    static String toSlug(String raw) {
        String normalized = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (normalized.isEmpty()) {
            throw new InvalidCategoryException("Slug-ul generat este invalid");
        }
        return normalized;
    }
}