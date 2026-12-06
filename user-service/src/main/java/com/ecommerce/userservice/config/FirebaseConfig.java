package com.ecommerce.userservice.config;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/** Firebase Admin: folosit doar ca sa seteze custom claim-ul "role" cand se schimba rolul cuiva. */
@Configuration
public class FirebaseConfig {

    @Bean
    @ConditionalOnProperty(name = "firebase.dev-mode", havingValue = "false", matchIfMissing = true)
    FirebaseAuth firebaseAuth(@Value("${firebase.credentials-path}") String credentialsPath,
                              @Value("${firebase.project-id}") String projectId) throws IOException {
        if (FirebaseApp.getApps().isEmpty()) {
            if (!new File(credentialsPath).canRead()) {
                throw new IllegalStateException("Cheia Firebase lipseste: " + credentialsPath
                        + ". Puneti acolo cheia de service account sau, doar pentru teste locale, FIREBASE_DEV_MODE=true.");
            }
            try (InputStream in = new FileInputStream(credentialsPath)) {
                FirebaseApp.initializeApp(FirebaseOptions.builder()
                        .setCredentials(GoogleCredentials.fromStream(in))
                        .setProjectId(projectId)
                        .build());
            }
        }
        return FirebaseAuth.getInstance();
    }
}
