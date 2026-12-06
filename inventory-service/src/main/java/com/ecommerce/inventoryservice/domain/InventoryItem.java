package com.ecommerce.inventoryservice.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "inventory",
        indexes = @Index(name = "idx_inventory_product_id", columnList = "product_id", unique = true)
)
public class InventoryItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "product_id", nullable = false, unique = true)
    private String productId;

    @Column(name = "seller_id", nullable = false)
    private String sellerId;

    @Column(name = "stock_quantity", nullable = false)
    private int stockQuantity;

    @Column(name = "reserved_qty", nullable = false)
    private int reservedQuantity;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected InventoryItem() {
    }

    public InventoryItem(String productId, String sellerId, int stockQuantity) {
        this.productId = productId;
        this.sellerId = sellerId;
        this.stockQuantity = stockQuantity;
        this.reservedQuantity = 0;
    }

    @PrePersist
    @PreUpdate
    void touch() {
        this.updatedAt = Instant.now();
    }

    public int availableQuantity() {
        return stockQuantity - reservedQuantity;
    }

    public boolean canReserve(int quantity) {
        return quantity > 0 && availableQuantity() >= quantity;
    }

    public void reserve(int quantity) {
        if (!canReserve(quantity)) {
            throw new IllegalStateException("Stoc insuficient pentru produsul " + productId);
        }
        this.reservedQuantity += quantity;
    }

    public void confirm(int quantity) {
        this.stockQuantity -= quantity;
        this.reservedQuantity -= quantity;
    }

    public void release(int quantity) {
        this.reservedQuantity = Math.max(0, this.reservedQuantity - quantity);
    }

    /** Anularea unei vanzari confirmate: produsele se intorc in stoc. */
    public void returnSold(int quantity) {
        this.stockQuantity += quantity;
    }

    public void assignSeller(String sellerId) {
        this.sellerId = sellerId;
    }

    public void updateStock(int newStockQuantity) {
        if (newStockQuantity < this.reservedQuantity) {
            throw new IllegalStateException(
                    "Stocul nu poate fi mai mic decat cantitatea deja rezervata (" + this.reservedQuantity + ")");
        }
        this.stockQuantity = newStockQuantity;
    }

    public UUID getId() {
        return id;
    }

    public String getProductId() {
        return productId;
    }

    public String getSellerId() {
        return sellerId;
    }

    public int getStockQuantity() {
        return stockQuantity;
    }

    public int getReservedQuantity() {
        return reservedQuantity;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}