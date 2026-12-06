package com.ecommerce.notificationservice.service;

import com.ecommerce.notificationservice.domain.DeviceToken;
import com.ecommerce.notificationservice.repository.DeviceTokenRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeviceServiceTest {

    @Mock private DeviceTokenRepository devices;

    private DeviceService service;

    @BeforeEach
    void setUp() {
        service = new DeviceService(devices);
    }

    @Test
    void registerSavesTokenForUser() {
        service.register("user-1", "tok", "WEB");

        ArgumentCaptor<DeviceToken> captor = ArgumentCaptor.forClass(DeviceToken.class);
        verify(devices).save(captor.capture());
        assertThat(captor.getValue().getToken()).isEqualTo("tok");
        assertThat(captor.getValue().getUserId()).isEqualTo("user-1");
        assertThat(captor.getValue().getPlatform()).isEqualTo("WEB");
    }

    @Test
    void ownerCanUnregisterDevice() {
        DeviceToken token = new DeviceToken("tok", "user-1", "WEB");
        when(devices.findById("tok")).thenReturn(Optional.of(token));

        service.unregister("user-1", "tok");

        verify(devices).delete(token);
    }

    @Test
    void cannotUnregisterAnotherUsersDevice() {
        when(devices.findById("tok")).thenReturn(Optional.of(new DeviceToken("tok", "user-2", "WEB")));

        service.unregister("user-1", "tok");

        verify(devices, never()).delete(any());
    }

    @Test
    void unknownTokenIsIgnored() {
        when(devices.findById("tok")).thenReturn(Optional.empty());

        service.unregister("user-1", "tok");

        verify(devices, never()).delete(any());
    }
}
