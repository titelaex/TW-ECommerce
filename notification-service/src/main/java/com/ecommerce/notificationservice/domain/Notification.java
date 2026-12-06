package com.ecommerce.notificationservice.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * O notificare din istoricul userului (clopotelul din UI).
 * userId e un ID logic (Firebase UID), fara FK catre baza altui serviciu.
 */
@Entity
@Table(name = "notifications", indexes = @Index(name = "idx_notifications_user_created", columnList = "userId, createdAt"))
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private NotificationType type;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, length = 1000)
    private String body;

    /** Datele de context (ex. orderId, total), salvate ca jsonb. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, String> data = new HashMap<>();

    @Column(name = "is_read", nullable = false)
    private boolean read;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DeliveryStatus deliveryStatus;

    @Column(nullable = false)
    private Instant createdAt;

    protected Notification() {
    }

    public Notification(String userId, NotificationType type, Map<String, String> data) {
        this.userId = userId;
        this.type = type;
        this.data = new HashMap<>(data);
        this.title = type.title(data);
        this.body = type.body(data);
        this.deliveryStatus = DeliveryStatus.PENDING;
        this.createdAt = Instant.now();
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public void markRead() {
        this.read = true;
    }

    public void setDeliveryStatus(DeliveryStatus deliveryStatus) {
        this.deliveryStatus = deliveryStatus;
    }

    public UUID getId() { return id; }
    public String getUserId() { return userId; }
    public NotificationType getType() { return type; }
    public String getTitle() { return title; }
    public String getBody() { return body; }
    public Map<String, String> getData() { return data; }
    public boolean isRead() { return read; }
    public DeliveryStatus getDeliveryStatus() { return deliveryStatus; }
    public Instant getCreatedAt() { return createdAt; }
}
