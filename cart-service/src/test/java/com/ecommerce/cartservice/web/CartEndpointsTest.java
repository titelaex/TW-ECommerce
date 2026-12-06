package com.ecommerce.cartservice.web;

import com.ecommerce.cartservice.dto.AddItemRequest;
import com.ecommerce.cartservice.dto.CartItemResponse;
import com.ecommerce.cartservice.dto.CartResponse;
import com.ecommerce.cartservice.service.CartService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest
class CartEndpointsTest {

    private static final UUID PRODUCT = UUID.randomUUID();

    @Autowired
    MockMvc mvc;

    @MockitoBean
    CartService cartService;

    private static CartResponse cart(boolean available) {
        BigDecimal price = new BigDecimal("25.50");
        return new CartResponse("buyer-1", List.of(new CartItemResponse(PRODUCT, "seller-1", "Cana", price, 2,
                new BigDecimal("51.00"), available, false, price)), new BigDecimal("51.00"), null);
    }

    /** Contractul din docs/order-notification-architecture.md (2.6): order-service citeste exact aceste nume. */
    @Test
    void internalCartUsesTheFieldNamesOrderServiceReads() throws Exception {
        when(cartService.get("buyer-1")).thenReturn(cart(false));

        mvc.perform(get("/internal/carts/buyer-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value("buyer-1"))
                .andExpect(jsonPath("$.items[0].productId").value(PRODUCT.toString()))
                .andExpect(jsonPath("$.items[0].sellerId").value("seller-1"))
                .andExpect(jsonPath("$.items[0].productName").value("Cana"))
                .andExpect(jsonPath("$.items[0].unitPrice").value(25.50))
                .andExpect(jsonPath("$.items[0].quantity").value(2))
                .andExpect(jsonPath("$.items[0].available").value(false));
    }

    @Test
    void publicCartKeepsItsOwnFieldNames() throws Exception {
        when(cartService.get("buyer-1")).thenReturn(cart(true));

        mvc.perform(get("/api/cart").header("X-User-Id", "buyer-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].name").value("Cana"))
                .andExpect(jsonPath("$.items[0].price").value(25.50))
                .andExpect(jsonPath("$.total").value(51.00));
    }

    @Test
    void orderServiceCanEmptyTheCart() throws Exception {
        mvc.perform(delete("/internal/carts/buyer-1")).andExpect(status().isNoContent());

        verify(cartService).clear("buyer-1");
    }

    /** Doua adaugari simultane creeaza amandoua cosul; cea care pierde cursa reia pe cosul existent. */
    @Test
    void addingIsRetriedWhenAnotherRequestCreatedTheCartFirst() throws Exception {
        when(cartService.addItem(eq("buyer-1"), any(AddItemRequest.class)))
                .thenThrow(new DataIntegrityViolationException("carts_user_id_key"))
                .thenReturn(cart(true));

        mvc.perform(post("/api/cart/items").header("X-User-Id", "buyer-1").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"" + PRODUCT + "\",\"quantity\":1}"))
                .andExpect(status().isOk());
    }

    @Test
    void addingThatKeepsConflictingGives409() throws Exception {
        when(cartService.addItem(eq("buyer-1"), any(AddItemRequest.class)))
                .thenThrow(new DataIntegrityViolationException("carts_user_id_key"));

        mvc.perform(post("/api/cart/items").header("X-User-Id", "buyer-1").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"" + PRODUCT + "\",\"quantity\":1}"))
                .andExpect(status().isConflict());
    }
}
