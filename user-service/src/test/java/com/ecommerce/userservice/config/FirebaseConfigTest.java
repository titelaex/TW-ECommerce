package com.ecommerce.userservice.config;

import com.google.firebase.auth.FirebaseAuth;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class FirebaseConfigTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(FirebaseConfig.class)
            .withPropertyValues("firebase.credentials-path=lipseste.json", "firebase.project-id=test");

    @Test
    void devModeStartsWithoutFirebaseKey() {
        context.withPropertyValues("firebase.dev-mode=true")
                .run(c -> assertThat(c).hasNotFailed().doesNotHaveBean(FirebaseAuth.class));
    }

    @Test
    void missingKeyOutsideDevModeStopsStartupWithAClearMessage() {
        context.run(c -> assertThat(c).getFailure().rootCause()
                .hasMessageContaining("lipseste.json").hasMessageContaining("FIREBASE_DEV_MODE"));
    }
}
