package com.ecommerce.notificationservice.service;

import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.SendResponse;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** FirebaseMessaging e mock-uit: nu se trimite nimic real catre FCM. */
class FcmPushSenderTest {

    private final FirebaseMessaging messaging = mock(FirebaseMessaging.class);
    private final FcmPushSender sender = new FcmPushSender(messaging);

    private static SendResponse ok() {
        SendResponse r = mock(SendResponse.class);
        when(r.isSuccessful()).thenReturn(true);
        return r;
    }

    private static SendResponse failed(MessagingErrorCode code) {
        FirebaseMessagingException e = mock(FirebaseMessagingException.class);
        when(e.getMessagingErrorCode()).thenReturn(code);
        SendResponse r = mock(SendResponse.class);
        when(r.isSuccessful()).thenReturn(false);
        when(r.getException()).thenReturn(e);
        return r;
    }

    @Test
    void reportsSuccessesAndInvalidTokens() throws Exception {
        List<SendResponse> responses = List.of(
                ok(), failed(MessagingErrorCode.UNREGISTERED), failed(MessagingErrorCode.UNAVAILABLE));
        BatchResponse batch = mock(BatchResponse.class);
        when(batch.getSuccessCount()).thenReturn(1);
        when(batch.getResponses()).thenReturn(responses);
        when(messaging.sendEachForMulticast(any(MulticastMessage.class))).thenReturn(batch);

        PushSender.Result result = sender.send(List.of("good", "expired", "busy"), "Titlu", "Text", Map.of("k", "v"));

        assertThat(sender.isEnabled()).isTrue();
        assertThat(result.successCount()).isEqualTo(1);
        // UNAVAILABLE e o eroare temporara: token-ul ramane
        assertThat(result.invalidTokens()).containsExactly("expired");
    }

    @Test
    void fcmOutageBecomesPushException() throws Exception {
        FirebaseMessagingException e = mock(FirebaseMessagingException.class);
        when(e.getMessage()).thenReturn("down");
        when(messaging.sendEachForMulticast(any(MulticastMessage.class))).thenThrow(e);

        assertThatThrownBy(() -> sender.send(List.of("t"), "Titlu", "Text", Map.of()))
                .isInstanceOf(PushSender.PushException.class)
                .hasMessageContaining("down");
    }

    @Test
    void disabledSenderSendsNothing() {
        DisabledPushSender disabled = new DisabledPushSender();

        assertThat(disabled.isEnabled()).isFalse();
        assertThat(disabled.send(List.of("t"), "a", "b", Map.of()).successCount()).isZero();
    }
}
