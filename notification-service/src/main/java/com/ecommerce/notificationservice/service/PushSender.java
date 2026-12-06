package com.ecommerce.notificationservice.service;

import java.util.List;
import java.util.Map;

/** Trimiterea push-urilor; izolata intr-o interfata ca sa poata fi mock-uita in teste. */
public interface PushSender {

    /** false cand FCM nu e configurat (lipseste cheia Firebase). */
    boolean isEnabled();

    /**
     * @return cate trimiteri au reusit si ce token-uri sunt invalide (de sters)
     * @throws PushException daca FCM e indisponibil
     */
    Result send(List<String> tokens, String title, String body, Map<String, String> data);

    record Result(int successCount, List<String> invalidTokens) {
    }

    class PushException extends RuntimeException {
        public PushException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
