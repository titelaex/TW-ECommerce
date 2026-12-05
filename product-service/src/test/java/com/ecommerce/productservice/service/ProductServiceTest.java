package com.ecommerce.productservice.service;

import com.ecommerce.productservice.domain.Category;
import com.ecommerce.productservice.domain.Product;
import com.ecommerce.productservice.dto.CreateProductRequest;
import com.ecommerce.productservice.dto.ProductResponse;
import com.ecommerce.productservice.exception.ForbiddenException;
import com.ecommerce.productservice.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.ecommerce.productservice.web.UserHeaders.ROLE_CUSTOMER;
import static com.ecommerce.productservice.web.UserHeaders.ROLE_SELLER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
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
        Category leaf = new Category("Telefoane", "telefoane", null);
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
    void deletePerformsSoftDeleteOnly() {
        UUID productId = UUID.randomUUID();
        Category leaf = new Category("Telefoane", "telefoane", null);
        Product product = new Product("iPhone 16", "Nou", new BigDecimal("4500.00"), "seller-1", leaf, List.of());
        when(productRepository.findByIdAndActiveTrue(productId)).thenReturn(Optional.of(product));

        productService.delete(productId, "seller-1", ROLE_SELLER);

        assertFalse(product.isActive());
    }

    @Test
    void deleteRejectsDifferentSeller() {
        UUID productId = UUID.randomUUID();
        Category leaf = new Category("Telefoane", "telefoane", null);
        Product product = new Product("iPhone 16", "Nou", new BigDecimal("4500.00"), "seller-1", leaf, List.of());
        when(productRepository.findByIdAndActiveTrue(productId)).thenReturn(Optional.of(product));

        assertThrows(ForbiddenException.class, () ->
                productService.delete(productId, "seller-2", ROLE_SELLER));
        assertTrue(product.isActive());
    }
}