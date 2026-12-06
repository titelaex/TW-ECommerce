package com.ecommerce.productservice.service;

import com.ecommerce.productservice.domain.Category;
import com.ecommerce.productservice.dto.CategoryResponse;
import com.ecommerce.productservice.dto.CreateCategoryRequest;
import com.ecommerce.productservice.exception.DuplicateSlugException;
import com.ecommerce.productservice.exception.ForbiddenException;
import com.ecommerce.productservice.exception.InvalidCategoryException;
import com.ecommerce.productservice.repository.CategoryRepository;
import com.ecommerce.productservice.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static com.ecommerce.productservice.web.UserHeaders.ROLE_ADMIN;
import static com.ecommerce.productservice.web.UserHeaders.ROLE_SELLER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private CategoryService categoryService;

    @Test
    void createCategoryGeneratesNormalizedSlug() {
        when(categoryRepository.existsBySlug("telefoane-mobile")).thenReturn(false);
        when(categoryRepository.save(any(Category.class))).thenAnswer(inv -> inv.getArgument(0));

        CategoryResponse response = categoryService.create(
                new CreateCategoryRequest("Telefoane Mobile!", null, null),
                ROLE_ADMIN
        );

        assertEquals("Telefoane Mobile!", response.name());
        assertEquals("telefoane-mobile", response.slug());
        assertTrue(response.leaf());
    }

    @Test
    void createCategoryRejectsNonAdmin() {
        assertThrows(ForbiddenException.class, () ->
                categoryService.create(new CreateCategoryRequest("Electronice", null, null), ROLE_SELLER));
    }

    @Test
    void createCategoryRejectsDuplicateSlug() {
        when(categoryRepository.existsBySlug("electronice")).thenReturn(true);

        assertThrows(DuplicateSlugException.class, () ->
                categoryService.create(new CreateCategoryRequest("Electronice", null, null), ROLE_ADMIN));
    }

    @Test
    void requireLeafCategoryRejectsParentCategoryWithChildren() {
        UUID parentId = UUID.randomUUID();
        Category parent = new Category("Electronice", "electronice", null);
        when(categoryRepository.findById(parentId)).thenReturn(Optional.of(parent));
        when(categoryRepository.existsByParentId(parentId)).thenReturn(true);

        assertThrows(InvalidCategoryException.class, () -> categoryService.requireLeafCategory(parentId));
    }
}