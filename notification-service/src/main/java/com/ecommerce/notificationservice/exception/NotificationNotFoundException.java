package com.ecommerce.notificationservice.exception;

import java.util.UUID;

public class NotificationNotFoundException extends RuntimeException {

    public NotificationNotFoundException(UUID id) {
        super("Notificarea " + id + " nu exista");
    }
}
