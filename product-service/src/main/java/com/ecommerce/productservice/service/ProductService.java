package com.ecommerce.productservice.service;

import com.ecommerce.productservice.domain.Category;
import com.ecommerce.productservice.domain.Product;
import com.ecommerce.productservice.dto.CreateProductRequest;
import com.ecommerce.productservice.dto.ProductResponse;
import com.ecommerce.productservice.dto.UpdateProductRequest;
import com.ecommerce.productservice.exception.ForbiddenException;
import com.ecommerce.productservice.exception.ProductNotFoundException;
import com.ecommerce.productservice.repository.ProductRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.UUID;

import static com.ecommerce.productservice.web.UserHeaders.ROLE_ADMIN;
import static com.ecommerce.productservice.web.UserHeaders.ROLE_SELLER;

@Service
public class ProductService {

    private final ProductRepository productRepository;
    private final CategoryService categoryService;

    public ProductService(ProductRepository productRepository, CategoryService categoryService) {
        this.productRepository = productRepository;
        this.categoryService = categoryService;
    }

    @Transactional
    public ProductResponse create(CreateProductRequest request, String userId, String role) {
        if (!ROLE_SELLER.equals(role) && !ROLE_ADMIN.equals(role)) {
            throw new ForbiddenException("Doar vanzatorii sau administratorii pot adauga produse");
        }

        Category category = categoryService.requireLeafCategory(request.categoryId());
        Product product = new Product(
                request.title().trim(),
                request.description(),
                request.price(),
                userId,
                category,
                request.imageUrls()
        );
        return ProductResponse.from(productRepository.save(product));
    }

    @Transactional(readOnly = true)
    public ProductResponse getById(UUID id) {
        Product product = productRepository.findByIdAndActiveTrue(id)
                .orElseThrow(() -> new ProductNotFoundException(id));
        return ProductResponse.from(product);
    }

    /** Pentru celelalte servicii: intoarce si produsele dezactivate (active = false). */
    @Transactional(readOnly = true)
    public ProductResponse getForServices(UUID id) {
        return productRepository.findById(id)
                .map(ProductResponse::from)
                .orElseThrow(() -> new ProductNotFoundException(id));
    }

    @Transactional
    public ProductResponse update(UUID id, UpdateProductRequest request, String userId, String role) {
        Product product = productRepository.findByIdAndActiveTrue(id)
                .orElseThrow(() -> new ProductNotFoundException(id));
        requireOwnerOrAdmin(product, userId, role);

        if (!product.getCategory().getId().equals(request.categoryId())) {
            product.setCategory(categoryService.requireLeafCategory(request.categoryId()));
        }

        product.setTitle(request.title().trim());
        product.setDescription(request.description());
        product.setPrice(request.price());
        product.setImageUrls(request.imageUrls());

        return ProductResponse.from(productRepository.save(product));
    }

    /**
     * Soft delete: seteaza is_active = false, fara a sterge randul din DB,
     * pentru a pastra integritatea istoricului de comenzi.
     */
    @Transactional
    public void delete(UUID id, String userId, String role) {
        Product product = productRepository.findByIdAndActiveTrue(id)
                .orElseThrow(() -> new ProductNotFoundException(id));
        requireOwnerOrAdmin(product, userId, role);

        product.deactivate();
        productRepository.save(product);
    }

    @Transactional(readOnly = true)
    public Page<ProductResponse> listBySeller(String sellerId, Pageable pageable) {
        return productRepository.findBySellerId(sellerId, pageable)
                .map(ProductResponse::from);
    }

    @Transactional(readOnly = true)
    public Page<ProductResponse> search(String query,
                                        UUID categoryId,
                                        BigDecimal minPrice,
                                        BigDecimal maxPrice,
                                        Pageable pageable) {
        Specification<Product> spec = (root, cq, cb) -> cb.isTrue(root.get("active"));

        if (StringUtils.hasText(query)) {
            String pattern = "%" + query.trim().toLowerCase() + "%";
            spec = spec.and((root, cq, cb) -> cb.or(
                    cb.like(cb.lower(root.get("title")), pattern),
                    cb.like(cb.lower(root.get("description")), pattern)
            ));
        }

        if (categoryId != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("category").get("id"), categoryId));
        }

        if (minPrice != null) {
            spec = spec.and((root, cq, cb) -> cb.greaterThanOrEqualTo(root.get("price"), minPrice));
        }

        if (maxPrice != null) {
            spec = spec.and((root, cq, cb) -> cb.lessThanOrEqualTo(root.get("price"), maxPrice));
        }

        return productRepository.findAll(spec, pageable).map(ProductResponse::from);
    }

    private void requireOwnerOrAdmin(Product product, String userId, String role) {
        if (!product.getSellerId().equals(userId) && !ROLE_ADMIN.equals(role)) {
            throw new ForbiddenException("Poti modifica sau sterge doar propriile produse");
        }
    }
}