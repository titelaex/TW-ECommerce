package com.ecommerce.productservice.service;

import com.ecommerce.productservice.domain.Category;
import com.ecommerce.productservice.domain.Product;
import com.ecommerce.productservice.dto.CreateProductRequest;
import com.ecommerce.productservice.dto.ProductResponse;
import com.ecommerce.productservice.dto.UpdateProductRequest;
import com.ecommerce.productservice.exception.ForbiddenException;
import com.ecommerce.productservice.exception.ProductNotFoundException;
import com.ecommerce.productservice.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.ecommerce.productservice.web.UserHeaders.ROLE_ADMIN;
import static com.ecommerce.productservice.web.UserHeaders.ROLE_CUSTOMER;
import static com.ecommerce.productservice.web.UserHeaders.ROLE_SELLER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CategoryService categoryService;

    @InjectMocks
    private ProductService productService;

    @Test
    void createProductSucceedsForSeller() {
        UUID categoryId = UUID.randomUUID();
        Category leaf = categoryWithId(categoryId, "Telefoane");
        when(categoryService.requireLeafCategory(categoryId)).thenReturn(leaf);
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

        ProductResponse response = productService.create(
                new CreateProductRequest("iPhone 16", "Nou", new BigDecimal("4500.00"), categoryId, List.of()),
                "seller-1",
                ROLE_SELLER
        );

        assertEquals("iPhone 16", response.title());
        assertEquals("seller-1", response.sellerId());
        assertTrue(response.active());
    }

    @Test
    void createProductRejectsCustomer() {
        CreateProductRequest request = new CreateProductRequest(
                "iPhone 16", "Nou", new BigDecimal("4500.00"), UUID.randomUUID(), List.of());

        assertThrows(ForbiddenException.class, () ->
                productService.create(request, "customer-1", ROLE_CUSTOMER));
    }

    @Test
    void getByIdReturnsActiveProductOrThrowsNotFound() {
        UUID productId = UUID.randomUUID();
        Category leaf = categoryWithId(UUID.randomUUID(), "Telefoane");
        Product product = new Product("iPhone 16", "Nou", new BigDecimal("4500.00"), "seller-1", leaf, List.of());

        when(productRepository.findByIdAndActiveTrue(productId)).thenReturn(Optional.of(product));
        assertEquals("iPhone 16", productService.getById(productId).title());

        UUID missingId = UUID.randomUUID();
        when(productRepository.findByIdAndActiveTrue(missingId)).thenReturn(Optional.empty());
        assertThrows(ProductNotFoundException.class, () -> productService.getById(missingId));
    }

    /** Cosul trebuie sa afle ca un produs a fost sters, nu doar ca "nu exista". */
    @Test
    void otherServicesSeeInactiveProducts() {
        UUID productId = UUID.randomUUID();
        Category leaf = categoryWithId(UUID.randomUUID(), "Telefoane");
        Product product = new Product("iPhone 16", "Nou", new BigDecimal("4500.00"), "seller-1", leaf, List.of());
        product.deactivate();
        when(productRepository.findById(productId)).thenReturn(Optional.of(product));
        assertFalse(productService.getForServices(productId).active());

        UUID missingId = UUID.randomUUID();
        when(productRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThrows(ProductNotFoundException.class, () -> productService.getForServices(missingId));
    }

    @Test
    void updateProductChangesFieldsAndCategoryForOwnerOrAdmin() {
        UUID productId = UUID.randomUUID();
        UUID oldCategoryId = UUID.randomUUID();
        UUID newCategoryId = UUID.randomUUID();
        Category oldCat = categoryWithId(oldCategoryId, "Telefoane");
        Category newCat = categoryWithId(newCategoryId, "Smartphone");
        Product product = new Product("iPhone 15", "Vechi", new BigDecimal("3500.00"), "seller-1", oldCat, List.of());

        when(productRepository.findByIdAndActiveTrue(productId)).thenReturn(Optional.of(product));
        when(categoryService.requireLeafCategory(newCategoryId)).thenReturn(newCat);
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdateProductRequest req = new UpdateProductRequest(
                "iPhone 16 Pro", "Sigilat", new BigDecimal("5200.00"), newCategoryId, List.of("https://img/1.jpg"));
        ProductResponse updated = productService.update(productId, req, "admin-1", ROLE_ADMIN);

        assertEquals("iPhone 16 Pro", updated.title());
        assertEquals(new BigDecimal("5200.00"), updated.price());
        assertEquals(newCategoryId, updated.categoryId());
    }

    @Test
    void updateProductRejectsDifferentSeller() {
        UUID productId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        Category cat = categoryWithId(categoryId, "Telefoane");
        Product product = new Product("iPhone 16", "Nou", new BigDecimal("4500.00"), "seller-1", cat, List.of());

        when(productRepository.findByIdAndActiveTrue(productId)).thenReturn(Optional.of(product));

        UpdateProductRequest req = new UpdateProductRequest(
                "Hack", "Desc", new BigDecimal("1.00"), categoryId, List.of());
        assertThrows(ForbiddenException.class, () ->
                productService.update(productId, req, "seller-2", ROLE_SELLER));
    }

    @Test
    void deletePerformsSoftDeleteOnly() {
        UUID productId = UUID.randomUUID();
        Category leaf = categoryWithId(UUID.randomUUID(), "Telefoane");
        Product product = new Product("iPhone 16", "Nou", new BigDecimal("4500.00"), "seller-1", leaf, List.of());
        when(productRepository.findByIdAndActiveTrue(productId)).thenReturn(Optional.of(product));

        productService.delete(productId, "seller-1", ROLE_SELLER);

        assertFalse(product.isActive());
    }

    @Test
    void deleteRejectsDifferentSeller() {
        UUID productId = UUID.randomUUID();
        Category leaf = categoryWithId(UUID.randomUUID(), "Telefoane");
        Product product = new Product("iPhone 16", "Nou", new BigDecimal("4500.00"), "seller-1", leaf, List.of());
        when(productRepository.findByIdAndActiveTrue(productId)).thenReturn(Optional.of(product));

        assertThrows(ForbiddenException.class, () ->
                productService.delete(productId, "seller-2", ROLE_SELLER));
        assertTrue(product.isActive());
    }

    @Test
    void listBySellerReturnsPagedProducts() {
        Pageable pageable = PageRequest.of(0, 10);
        Category leaf = categoryWithId(UUID.randomUUID(), "Telefoane");
        Product product = new Product("iPhone 16", "Nou", new BigDecimal("4500.00"), "seller-1", leaf, List.of());
        when(productRepository.findBySellerId("seller-1", pageable)).thenReturn(new PageImpl<>(List.of(product)));

        Page<ProductResponse> page = productService.listBySeller("seller-1", pageable);

        assertEquals(1, page.getTotalElements());
        assertEquals("iPhone 16", page.getContent().get(0).title());
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchAppliesFiltersAndReturnsResults() {
        Pageable pageable = PageRequest.of(0, 10);
        UUID categoryId = UUID.randomUUID();
        Category leaf = categoryWithId(categoryId, "Telefoane");
        Product product = new Product("iPhone 16", "Nou", new BigDecimal("4500.00"), "seller-1", leaf, List.of());

        when(productRepository.findAll(any(Specification.class), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(product)));

        Page<ProductResponse> result = productService.search(
                "iphone", categoryId, new BigDecimal("1000"), new BigDecimal("5000"), pageable);

        assertEquals(1, result.getTotalElements());
        assertEquals("iPhone 16", result.getContent().get(0).title());
    }

    private static Category categoryWithId(UUID id, String name) {
        Category category = new Category(name, name.toLowerCase(), null);
        ReflectionTestUtils.setField(category, "id", id);
        return category;
    }
}