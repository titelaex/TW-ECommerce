package com.ecommerce.notificationservice.service;

import com.ecommerce.notificationservice.domain.DeliveryStatus;
import com.ecommerce.notificationservice.domain.DeviceToken;
import com.ecommerce.notificationservice.domain.Notification;
import com.ecommerce.notificationservice.domain.NotificationType;
import com.ecommerce.notificationservice.dto.NotificationResponse;
import com.ecommerce.notificationservice.dto.SendNotificationRequest;
import com.ecommerce.notificationservice.exception.NotificationNotFoundException;
import com.ecommerce.notificationservice.repository.DeviceTokenRepository;
import com.ecommerce.notificationservice.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Repository-urile si FCM (PushSender) sunt mock-uite: testele nu ating PostgreSQL sau Firebase. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class NotificationServiceTest {

    private static final String USER = "user-1";
    private static final UUID NOTIFICATION_ID = UUID.randomUUID();

    @Mock private NotificationRepository notifications;
    @Mock private DeviceTokenRepository devices;
    @Mock private PushSender pushSender;

    private NotificationService service;

    @BeforeEach
    void setUp() {
        service = new NotificationService(notifications, devices, pushSender);
        when(notifications.save(any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            if (n.getId() == null) {
                ReflectionTestUtils.setField(n, "id", NOTIFICATION_ID);
            }
            return n;
        });
        when(pushSender.isEnabled()).thenReturn(true);
    }

    private static SendNotificationRequest confirmed() {
        return new SendNotificationRequest(USER, NotificationType.ORDER_CONFIRMED,
                Map.of("orderId", "A1", "total", "120.00 RON"));
    }

    private void userHasDevices(String... tokens) {
        when(devices.findByUserId(USER)).thenReturn(
                java.util.Arrays.stream(tokens).map(t -> new DeviceToken(t, USER, "WEB")).toList());
    }

    private Notification lastSaved() {
        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notifications, org.mockito.Mockito.atLeastOnce()).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void sendRendersTemplateAndPushesToAllDevices() {
        userHasDevices("t1", "t2");
        when(pushSender.send(anyList(), anyString(), anyString(), anyMap())).thenReturn(new PushSender.Result(2, List.of()));

        UUID id = service.send(confirmed());

        assertThat(id).isEqualTo(NOTIFICATION_ID);
        Notification saved = lastSaved();
        assertThat(saved.getTitle()).isEqualTo("Comanda confirmata");
        assertThat(saved.getBody()).isEqualTo("Comanda A1 a fost platita. Total: 120.00 RON.");
        assertThat(saved.getDeliveryStatus()).isEqualTo(DeliveryStatus.SENT);
        assertThat(saved.isRead()).isFalse();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> data = ArgumentCaptor.forClass(Map.class);
        verify(pushSender).send(eq(List.of("t1", "t2")), eq("Comanda confirmata"), anyString(), data.capture());
        assertThat(data.getValue()).containsEntry("notificationId", NOTIFICATION_ID.toString())
                .containsEntry("orderId", "A1");
    }

    @Test
    void userWithoutDevicesKeepsNotificationOnlyInHistory() {
        userHasDevices();

        service.send(confirmed());

        assertThat(lastSaved().getDeliveryStatus()).isEqualTo(DeliveryStatus.NO_DEVICE);
        verify(pushSender, never()).send(anyList(), anyString(), anyString(), anyMap());
    }

    @Test
    void withoutFirebaseKeyPushIsSkipped() {
        userHasDevices("t1");
        when(pushSender.isEnabled()).thenReturn(false);

        service.send(confirmed());

        assertThat(lastSaved().getDeliveryStatus()).isEqualTo(DeliveryStatus.PUSH_DISABLED);
        verify(pushSender, never()).send(anyList(), anyString(), anyString(), anyMap());
    }

    @Test
    void invalidTokensAreDeleted() {
        userHasDevices("good", "expired");
        when(pushSender.send(anyList(), anyString(), anyString(), anyMap()))
                .thenReturn(new PushSender.Result(1, List.of("expired")));

        service.send(confirmed());

        verify(devices).deleteAllById(List.of("expired"));
        assertThat(lastSaved().getDeliveryStatus()).isEqualTo(DeliveryStatus.SENT);
    }

    @Test
    void noSuccessfulDeliveryIsMarkedFailed() {
        userHasDevices("expired");
        when(pushSender.send(anyList(), anyString(), anyString(), anyMap()))
                .thenReturn(new PushSender.Result(0, List.of("expired")));

        service.send(confirmed());

        assertThat(lastSaved().getDeliveryStatus()).isEqualTo(DeliveryStatus.FAILED);
    }

    @Test
    void fcmOutageIsMarkedFailedButNotificationIsKept() {
        userHasDevices("t1");
        when(pushSender.send(anyList(), anyString(), anyString(), anyMap()))
                .thenThrow(new PushSender.PushException("FCM indisponibil", null));

        UUID id = service.send(confirmed());

        assertThat(id).isEqualTo(NOTIFICATION_ID);
        assertThat(lastSaved().getDeliveryStatus()).isEqualTo(DeliveryStatus.FAILED);
        verify(devices, never()).deleteAllById(any());
    }

    @Test
    void missingDataIsTreatedAsEmpty() {
        userHasDevices();

        service.send(new SendNotificationRequest(USER, NotificationType.ORDER_DELIVERED, null));

        assertThat(lastSaved().getBody()).isEqualTo("Comanda {orderId} a fost livrata.");
    }

    @Test
    void listReturnsNewestNotificationsAsDtos() {
        Notification n = new Notification(USER, NotificationType.ORDER_SHIPPED, Map.of("orderId", "A1"));
        when(notifications.findByUserIdOrderByCreatedAtDesc(USER, PageRequest.of(0, 5))).thenReturn(List.of(n));

        List<NotificationResponse> result = service.listForUser(USER, 5);

        assertThat(result).singleElement().satisfies(r -> {
            assertThat(r.type()).isEqualTo(NotificationType.ORDER_SHIPPED);
            assertThat(r.body()).isEqualTo("Comanda A1 este in drum spre tine.");
            assertThat(r.deliveryStatus()).isEqualTo(DeliveryStatus.PENDING);
        });
    }

    @Test
    void countsUnread() {
        when(notifications.countByUserIdAndReadFalse(USER)).thenReturn(3L);

        assertThat(service.countUnread(USER)).isEqualTo(3L);
    }

    @Test
    void markReadSavesOnlyOnce() {
        Notification n = new Notification(USER, NotificationType.ORDER_SHIPPED, Map.of());
        when(notifications.findById(NOTIFICATION_ID)).thenReturn(Optional.of(n));

        service.markRead(USER, NOTIFICATION_ID);
        service.markRead(USER, NOTIFICATION_ID);

        assertThat(n.isRead()).isTrue();
        verify(notifications).save(n);
    }

    @Test
    void cannotMarkSomeoneElsesNotification() {
        Notification n = new Notification("user-2", NotificationType.ORDER_SHIPPED, Map.of());
        when(notifications.findById(NOTIFICATION_ID)).thenReturn(Optional.of(n));

        assertThatThrownBy(() -> service.markRead(USER, NOTIFICATION_ID))
                .isInstanceOf(NotificationNotFoundException.class);
        assertThat(n.isRead()).isFalse();
    }

    @Test
    void unknownNotificationGives404() {
        when(notifications.findById(NOTIFICATION_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.markRead(USER, NOTIFICATION_ID))
                .isInstanceOf(NotificationNotFoundException.class)
                .hasMessageContaining(NOTIFICATION_ID.toString());
    }
}
