package com.ecommerce.apigateway.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FirebaseConfigTest {

    private final FirebaseConfig config = new FirebaseConfig();

    @Test
    void missingKeyStopsStartupWithAClearMessage() {
        var props = new FirebaseProperties("target/nu-exista/firebase-service-account.json", "tw-ecommerce-test");

        assertThatThrownBy(() -> config.firebaseApp(props))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("firebase-service-account.json")
                .hasMessageContaining("FIREBASE_DEV_MODE=true");
    }

    @Test
    void devModeVerifierRejectsEveryRealToken() {
        TokenVerifier verifier = config.devModeTokenVerifier();

        assertThatThrownBy(() -> verifier.verify("eyJhbGciOiJSUzI1NiJ9.real.token"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
