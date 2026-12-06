package com.ecommerce.notificationservice.service;

import java.util.List;
import java.util.Map;

/** Folosit cand lipseste cheia Firebase: notificarile se salveaza, dar nu se trimite push. */
public class DisabledPushSender implements PushSender {

    @Override
    public boolean isEnabled() {
        return false;
    }

    @Override
    public Result send(List<String> tokens, String title, String body, Map<String, String> data) {
        return new Result(0, List.of());
    }
}
