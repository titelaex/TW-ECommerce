package com.ecommerce.notificationservice.config;

import com.ecommerce.notificationservice.service.DisabledPushSender;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FirebaseConfigTest {

    private final FirebaseConfig config = new FirebaseConfig();

    @Test
    void withoutCredentialsPushIsDisabledInsteadOfFailingStartup() throws Exception {
        assertThat(config.pushSender(new FirebaseProperties("", ""))).isInstanceOf(DisabledPushSender.class);
        assertThat(config.pushSender(new FirebaseProperties(null, null))).isInstanceOf(DisabledPushSender.class);
    }

    @Test
    void missingCredentialsFileDisablesPush() throws Exception {
        assertThat(config.pushSender(new FirebaseProperties("/nu/exista/cheie.json", "proj")))
                .isInstanceOf(DisabledPushSender.class);
    }
}
