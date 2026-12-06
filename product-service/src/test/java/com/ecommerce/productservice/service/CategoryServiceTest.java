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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.ecommerce.productservice.web.UserHeaders.ROLE_ADMIN;
import static com.ecommerce.productservice.web.UserHeaders.ROLE_SELLER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
    void createSubcategorySucceedsWhenParentHasNoProducts() {
        UUID parentId = UUID.randomUUID();
        Category parent = new Category("Electronice", "electronice", null);
        ReflectionTestUtils.setField(parent, "id", parentId);

        when(categoryRepository.existsBySlug("telefoane")).thenReturn(false);
        when(categoryRepository.findById(parentId)).thenReturn(Optional.of(parent));
        when(productRepository.existsByCategoryId(parentId)).thenReturn(false);
        when(categoryRepository.save(any(Category.class))).thenAnswer(inv -> inv.getArgument(0));

        CategoryResponse response = categoryService.create(
                new CreateCategoryRequest("Telefoane", null, parentId),
                ROLE_ADMIN
        );

        assertEquals(parentId, response.parentId());
        assertEquals("telefoane", response.slug());
        assertTrue(response.leaf());
    }

    @Test
    void createSubcategoryRejectsParentThatAlreadyHasProducts() {
        UUID parentId = UUID.randomUUID();
        Category parent = new Category("Electronice", "electronice", null);
        ReflectionTestUtils.setField(parent, "id", parentId);

        when(categoryRepository.existsBySlug("telefoane")).thenReturn(false);
        when(categoryRepository.findById(parentId)).thenReturn(Optional.of(parent));
        when(productRepository.existsByCategoryId(parentId)).thenReturn(true);

        assertThrows(InvalidCategoryException.class, () ->
                categoryService.create(new CreateCategoryRequest("Telefoane", null, parentId), ROLE_ADMIN));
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
    void listAllAndRootsReturnMappedCategories() {
        UUID rootId = UUID.randomUUID();
        Category root = new Category("Electronice", "electronice", null);
        ReflectionTestUtils.setField(root, "id", rootId);

        when(categoryRepository.findAll()).thenReturn(List.of(root));
        when(categoryRepository.findByParentIsNullOrderByNameAsc()).thenReturn(List.of(root));
        when(categoryRepository.existsByParentId(rootId)).thenReturn(true);

        List<CategoryResponse> all = categoryService.listAll();
        List<CategoryResponse> roots = categoryService.listRoots();

        assertEquals(1, all.size());
        assertFalse(all.get(0).leaf());
        assertEquals(1, roots.size());
    }

    @Test
    void listChildrenThrowsWhenParentMissing() {
        UUID missingId = UUID.randomUUID();
        when(categoryRepository.existsById(missingId)).thenReturn(false);

        assertThrows(CategoryNotFoundException.class, () -> categoryService.listChildren(missingId));
    }

    @Test
    void listChildrenReturnsSubcategories() {
        UUID parentId = UUID.randomUUID();
        UUID childId = UUID.randomUUID();
        Category parent = new Category("Electronice", "electronice", null);
        ReflectionTestUtils.setField(parent, "id", parentId);
        Category child = new Category("Telefoane", "telefoane", parent);
        ReflectionTestUtils.setField(child, "id", childId);

        when(categoryRepository.existsById(parentId)).thenReturn(true);
        when(categoryRepository.findByParentIdOrderByNameAsc(parentId)).thenReturn(List.of(child));
        when(categoryRepository.existsByParentId(childId)).thenReturn(false);

        List<CategoryResponse> children = categoryService.listChildren(parentId);

        assertEquals(1, children.size());
        assertTrue(children.get(0).leaf());
    }

    @Test
    void getBySlugReturnsCategoryOrThrowsNotFound() {
        UUID id = UUID.randomUUID();
        Category cat = new Category("Telefoane", "telefoane", null);
        ReflectionTestUtils.setField(cat, "id", id);

        when(categoryRepository.findBySlug("telefoane")).thenReturn(Optional.of(cat));
        when(categoryRepository.existsByParentId(id)).thenReturn(false);
        when(categoryRepository.findBySlug("inexistent")).thenReturn(Optional.empty());

        CategoryResponse found = categoryService.getBySlug("telefoane");
        assertEquals("Telefoane", found.name());
        assertThrows(CategoryNotFoundException.class, () -> categoryService.getBySlug("inexistent"));
    }

    @Test
    void requireLeafCategoryReturnsLeafAndRejectsParent() {
        UUID leafId = UUID.randomUUID();
        Category leaf = new Category("Telefoane", "telefoane", null);
        when(categoryRepository.findById(leafId)).thenReturn(Optional.of(leaf));
        when(categoryRepository.existsByParentId(leafId)).thenReturn(false);

        assertEquals(leaf, categoryService.requireLeafCategory(leafId));

        UUID parentId = UUID.randomUUID();
        Category parent = new Category("Electronice", "electronice", null);
        when(categoryRepository.findById(parentId)).thenReturn(Optional.of(parent));
        when(categoryRepository.existsByParentId(parentId)).thenReturn(true);

        assertThrows(InvalidCategoryException.class, () -> categoryService.requireLeafCategory(parentId));
    }
}