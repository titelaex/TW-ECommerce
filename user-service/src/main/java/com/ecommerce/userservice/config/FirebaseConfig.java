package com.ecommerce.userservice.config;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/** Firebase Admin: folosit doar ca sa seteze custom claim-ul "role" cand se schimba rolul cuiva. */
@Configuration
public class FirebaseConfig {

    @Bean
    FirebaseAuth firebaseAuth(@Value("${firebase.credentials-path}") String credentialsPath,
                              @Value("${firebase.project-id}") String projectId) throws IOException {
        if (FirebaseApp.getApps().isEmpty()) {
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
