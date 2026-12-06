package com.ecommerce.notificationservice.web;

import com.ecommerce.notificationservice.service.NotificationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(NotificationController.class)
class NotificationEndpointsTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    NotificationService notificationService;

    @Test
    void listUsesTheDefaultLimit() throws Exception {
        when(notificationService.listForUser("buyer-1", 20)).thenReturn(List.of());

        mvc.perform(get("/api/notifications").header("X-User-Id", "buyer-1")).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "101", "abc"})
    void invalidLimitIsABadRequestNotAServerError(String limit) throws Exception {
        mvc.perform(get("/api/notifications").param("limit", limit).header("X-User-Id", "buyer-1"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(notificationService);
    }
}
