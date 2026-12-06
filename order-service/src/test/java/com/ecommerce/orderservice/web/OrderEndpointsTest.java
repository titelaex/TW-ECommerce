package com.ecommerce.orderservice.web;

import com.ecommerce.orderservice.domain.Order;
import com.ecommerce.orderservice.exception.ProductUnavailableException;
import com.ecommerce.orderservice.service.OrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.data.util.TypeInformation;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest
class OrderEndpointsTest {

    private static final String ADDRESS = """
            {"shippingAddress":{"fullName":"%s","phone":"0712345678","street":"Str. Lunga 1",
             "city":"Brasov","county":"Brasov","postalCode":"500001"}}""";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    OrderService orderService;

    @Test
    void unknownSortFieldIsABadRequest() throws Exception {
        when(orderService.getHistory(any(), any()))
                .thenThrow(new PropertyReferenceException("abc", TypeInformation.of(Order.class), List.of()));

        mvc.perform(get("/api/orders?sort=abc").header("X-User-Id", "buyer-1")).andExpect(status().isBadRequest());
    }

    @Test
    void addressThatDoesNotFitTheDatabaseIsRefused() throws Exception {
        mvc.perform(post("/api/orders/checkout").header("X-User-Id", "buyer-1")
                        .contentType(MediaType.APPLICATION_JSON).content(ADDRESS.formatted("x".repeat(256))))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(orderService);
    }

    @Test
    void deletedProductInCartGives409() throws Exception {
        when(orderService.checkout(any(), any(), any())).thenThrow(new ProductUnavailableException(List.of("Cana")));

        mvc.perform(post("/api/orders/checkout").header("X-User-Id", "buyer-1")
                        .contentType(MediaType.APPLICATION_JSON).content(ADDRESS.formatted("Ion Popescu")))
                .andExpect(status().isConflict());
    }

    @Test
    void orderChangedInParallelGives409() throws Exception {
        when(orderService.cancel(any(), any(), any())).thenThrow(new OptimisticLockingFailureException("orders"));

        mvc.perform(post("/api/orders/{id}/cancel", UUID.randomUUID())
                        .header("X-User-Id", "buyer-1").header("X-User-Role", "CUSTOMER"))
                .andExpect(status().isConflict());
    }
}
