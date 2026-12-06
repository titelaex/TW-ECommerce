package com.ecommerce.notificationservice.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Token-ul FCM al unui device. Token-ul e cheia primara: acelasi device inregistrat de doua ori
 * nu se dubleaza, iar daca alt user se logheaza pe acelasi device, token-ul trece la el.
 * userId e un ID logic (Firebase UID), fara FK catre baza altui serviciu.
 */
@Entity
@Table(name = "device_tokens", indexes = @Index(name = "idx_device_tokens_user", columnList = "userId"))
public class DeviceToken {

    @Id
    @Column(length = 512)
    private String token;

    @Column(nullable = false)
    private String userId;

    @Column(nullable = false, length = 10)
    private String platform;

    private Instant updatedAt;

    protected DeviceToken() {
    }

    public DeviceToken(String token, String userId, String platform) {
        this.token = token;
        this.userId = userId;
        this.platform = platform;
    }

    @PrePersist
    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }

    public String getToken() { return token; }
    public String getUserId() { return userId; }
    public String getPlatform() { return platform; }
    public Instant getUpdatedAt() { return updatedAt; }
}
