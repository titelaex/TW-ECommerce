package com.ecommerce.cartservice.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Entity
@Table(name = "carts")
public class Cart {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Firebase UID; un singur cos per utilizator. Fara FK: userii sunt in alta baza. */
    @Column(nullable = false, unique = true)
    private String userId;

    @Column(nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "cart", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("addedAt ASC")
    private List<CartItem> items = new ArrayList<>();

    protected Cart() {
    }

    public Cart(String userId) {
        this.userId = userId;
    }

    @PrePersist
    void onCreate() {
        touch();
    }

    /** Apelat de service la orice modificare a produselor din cos. */
    public void touch() {
        updatedAt = Instant.now();
    }

    public Optional<CartItem> findItem(UUID productId) {
        return items.stream().filter(i -> i.getProductId().equals(productId)).findFirst();
    }

    public void addItem(CartItem item) {
        items.add(item);
    }

    public UUID getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public List<CartItem> getItems() {
        return items;
    }
}
