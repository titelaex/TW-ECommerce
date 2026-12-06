package com.ecommerce.notificationservice.service;

import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.SendResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Push prin Firebase Cloud Messaging. Creat de FirebaseConfig doar daca exista cheia Firebase. */
public class FcmPushSender implements PushSender {

    private final FirebaseMessaging messaging;

    public FcmPushSender(FirebaseMessaging messaging) {
        this.messaging = messaging;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public Result send(List<String> tokens, String title, String body, Map<String, String> data) {
        MulticastMessage message = MulticastMessage.builder()
                .addAllTokens(tokens)
                .setNotification(com.google.firebase.messaging.Notification.builder()
                        .setTitle(title)
                        .setBody(body)
                        .build())
                .putAllData(data)
                .build();
        try {
            BatchResponse response = messaging.sendEachForMulticast(message);
            List<String> invalid = new ArrayList<>();
            List<SendResponse> responses = response.getResponses();
            for (int i = 0; i < responses.size(); i++) {
                if (!responses.get(i).isSuccessful() && isInvalidToken(responses.get(i).getException())) {
                    invalid.add(tokens.get(i));
                }
            }
            return new Result(response.getSuccessCount(), invalid);
        } catch (FirebaseMessagingException e) {
            throw new PushException("FCM indisponibil: " + e.getMessage(), e);
        }
    }

    static boolean isInvalidToken(FirebaseMessagingException e) {
        return e != null && (e.getMessagingErrorCode() == MessagingErrorCode.UNREGISTERED
                || e.getMessagingErrorCode() == MessagingErrorCode.INVALID_ARGUMENT);
    }
}
