package com.ecommerce.notificationservice.service;

import com.ecommerce.notificationservice.domain.DeliveryStatus;
import com.ecommerce.notificationservice.domain.DeviceToken;
import com.ecommerce.notificationservice.domain.Notification;
import com.ecommerce.notificationservice.dto.NotificationResponse;
import com.ecommerce.notificationservice.dto.SendNotificationRequest;
import com.ecommerce.notificationservice.exception.NotificationNotFoundException;
import com.ecommerce.notificationservice.repository.DeviceTokenRepository;
import com.ecommerce.notificationservice.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository notifications;
    private final DeviceTokenRepository devices;
    private final PushSender pushSender;

    public NotificationService(NotificationRepository notifications, DeviceTokenRepository devices, PushSender pushSender) {
        this.notifications = notifications;
        this.devices = devices;
        this.pushSender = pushSender;
    }

    /**
     * 1. salveaza notificarea (apare in istoricul din aplicatie chiar daca push-ul esueaza)
     * 2. trimite push pe toate device-urile userului
     * 3. curata token-urile expirate si salveaza rezultatul livrarii
     */
    public UUID send(SendNotificationRequest request) {
        Map<String, String> data = request.data() == null ? Map.of() : request.data();
        Notification notification = notifications.save(new Notification(request.userId(), request.type(), data));

        List<String> tokens = devices.findByUserId(request.userId()).stream().map(DeviceToken::getToken).toList();
        notification.setDeliveryStatus(deliver(notification, tokens));
        notifications.save(notification);
        return notification.getId();
    }

    public List<NotificationResponse> listForUser(String userId, int limit) {
        return notifications.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, limit)).stream()
                .map(NotificationResponse::from)
                .toList();
    }

    public long countUnread(String userId) {
        return notifications.countByUserIdAndReadFalse(userId);
    }

    public void markRead(String userId, UUID notificationId) {
        Notification n = notifications.findById(notificationId)
                .filter(found -> found.getUserId().equals(userId))
                .orElseThrow(() -> new NotificationNotFoundException(notificationId));
        if (!n.isRead()) {
            n.markRead();
            notifications.save(n);
        }
    }

    private DeliveryStatus deliver(Notification n, List<String> tokens) {
        if (tokens.isEmpty()) {
            return DeliveryStatus.NO_DEVICE;
        }
        if (!pushSender.isEnabled()) {
            return DeliveryStatus.PUSH_DISABLED;
        }
        try {
            PushSender.Result result = pushSender.send(tokens, n.getTitle(), n.getBody(), withNotificationId(n));
            if (!result.invalidTokens().isEmpty()) {
                devices.deleteAllById(result.invalidTokens());
            }
            return result.successCount() > 0 ? DeliveryStatus.SENT : DeliveryStatus.FAILED;
        } catch (PushSender.PushException e) {
            // TODO: retry programat (@Scheduled) pentru notificarile FAILED
            log.error("Push pentru notificarea {} a esuat: {}", n.getId(), e.getMessage());
            return DeliveryStatus.FAILED;
        }
    }

    private static Map<String, String> withNotificationId(Notification n) {
        var copy = new HashMap<>(n.getData());
        copy.put("notificationId", String.valueOf(n.getId()));
        return copy;
    }
}
