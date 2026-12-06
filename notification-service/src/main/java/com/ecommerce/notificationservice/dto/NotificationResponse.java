package com.ecommerce.notificationservice.dto;

import com.ecommerce.notificationservice.domain.DeliveryStatus;
import com.ecommerce.notificationservice.domain.Notification;
import com.ecommerce.notificationservice.domain.NotificationType;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record NotificationResponse(
        UUID id,
        NotificationType type,
        String title,
        String body,
        Map<String, String> data,
        boolean read,
        DeliveryStatus deliveryStatus,
        Instant createdAt) {

    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(n.getId(), n.getType(), n.getTitle(), n.getBody(), n.getData(),
                n.isRead(), n.getDeliveryStatus(), n.getCreatedAt());
    }
}
