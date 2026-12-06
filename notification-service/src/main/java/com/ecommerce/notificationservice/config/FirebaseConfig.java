package com.ecommerce.notificationservice.config;

import com.ecommerce.notificationservice.service.DisabledPushSender;
import com.ecommerce.notificationservice.service.FcmPushSender;
import com.ecommerce.notificationservice.service.PushSender;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

@Configuration
public class FirebaseConfig {

    private static final Logger log = LoggerFactory.getLogger(FirebaseConfig.class);

    /**
     * Cu cheie Firebase: push real prin FCM. Fara cheie (ex. docker compose up pe un calculator nou):
     * serviciul porneste oricum, iar notificarile raman doar in istoricul din PostgreSQL.
     */
    @Bean
    public PushSender pushSender(FirebaseProperties props) throws IOException {
        if (!StringUtils.hasText(props.credentialsPath()) || !Files.isReadable(Path.of(props.credentialsPath()))) {
            log.warn("Cheia Firebase lipseste ({}): push-ul FCM este dezactivat.", props.credentialsPath());
            return new DisabledPushSender();
        }
        return new FcmPushSender(FirebaseMessaging.getInstance(firebaseApp(props)));
    }

    private static FirebaseApp firebaseApp(FirebaseProperties props) throws IOException {
        if (!FirebaseApp.getApps().isEmpty()) {
            return FirebaseApp.getInstance();
        }
        try (InputStream in = Files.newInputStream(Path.of(props.credentialsPath()))) {
            FirebaseOptions.Builder options = FirebaseOptions.builder().setCredentials(GoogleCredentials.fromStream(in));
            if (StringUtils.hasText(props.projectId())) {
                options.setProjectId(props.projectId());
            }
            return FirebaseApp.initializeApp(options.build());
        }
    }
}
