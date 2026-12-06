package com.ecommerce.cartservice.service;

import com.ecommerce.cartservice.client.ProductClient;
import com.ecommerce.cartservice.client.ProductInfo;
import com.ecommerce.cartservice.domain.Cart;
import com.ecommerce.cartservice.domain.CartItem;
import com.ecommerce.cartservice.dto.AddItemRequest;
import com.ecommerce.cartservice.dto.CartItemResponse;
import com.ecommerce.cartservice.dto.CartResponse;
import com.ecommerce.cartservice.exception.ConflictException;
import com.ecommerce.cartservice.exception.NotFoundException;
import com.ecommerce.cartservice.repository.CartRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.ResourceAccessException;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    private static final UUID PRODUCT_ID = UUID.randomUUID();

    @Mock
    private CartRepository cartRepository;

    @Mock
    private ProductClient productClient;

    @InjectMocks
    private CartService cartService;

    private static ProductInfo product(String price, boolean active) {
        return new ProductInfo(PRODUCT_ID, "Cana", new BigDecimal(price), "seller-1", active);
    }

    private static Cart cartWith(int quantity, String price) {
        Cart cart = new Cart("uid-1");
        CartItem item = new CartItem(cart, PRODUCT_ID);
        item.setName("Cana");
        item.setSellerId("seller-1");
        item.setPrice(new BigDecimal(price));
        item.setQuantity(quantity);
        cart.addItem(item);
        return cart;
    }

    @Test
    void addItemTakesPriceAndNameFromProductService() {
        when(productClient.findProduct(PRODUCT_ID)).thenReturn(Optional.of(product("25.50", true)));
        when(cartRepository.findByUserId("uid-1")).thenReturn(Optional.empty());
        when(cartRepository.save(any(Cart.class))).thenAnswer(inv -> inv.getArgument(0));

        CartResponse response = cartService.addItem("uid-1", new AddItemRequest(PRODUCT_ID, 2));

        CartItemResponse item = response.items().getFirst();
        assertEquals("Cana", item.name());
        assertEquals("seller-1", item.sellerId());
        assertEquals(new BigDecimal("51.00"), item.subtotal());
        assertEquals(new BigDecimal("51.00"), response.total());
    }

    @Test
    void addingSameProductAgainIncreasesQuantity() {
        Cart cart = cartWith(1, "10.00");
        when(productClient.findProduct(PRODUCT_ID)).thenReturn(Optional.of(product("10.00", true)));
        when(cartRepository.findByUserId("uid-1")).thenReturn(Optional.of(cart));
        when(cartRepository.save(cart)).thenReturn(cart);

        CartResponse response = cartService.addItem("uid-1", new AddItemRequest(PRODUCT_ID, 3));

        assertEquals(1, response.items().size());
        assertEquals(4, response.items().getFirst().quantity());
    }

    @Test
    void addUnknownProductIsNotFound() {
        when(productClient.findProduct(PRODUCT_ID)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> cartService.addItem("uid-1", new AddItemRequest(PRODUCT_ID, 1)));
        verify(cartRepository, never()).save(any());
    }

    @Test
    void addInactiveProductIsConflict() {
        when(productClient.findProduct(PRODUCT_ID)).thenReturn(Optional.of(product("10.00", false)));

        assertThrows(ConflictException.class, () -> cartService.addItem("uid-1", new AddItemRequest(PRODUCT_ID, 1)));
    }

    @Test
    void quantityAboveLimitIsConflict() {
        Cart cart = cartWith(CartService.MAX_QUANTITY, "10.00");
        when(productClient.findProduct(PRODUCT_ID)).thenReturn(Optional.of(product("10.00", true)));
        when(cartRepository.findByUserId("uid-1")).thenReturn(Optional.of(cart));

        assertThrows(ConflictException.class, () -> cartService.addItem("uid-1", new AddItemRequest(PRODUCT_ID, 1)));
    }

    @Test
    void getMarksChangedPriceAndInactiveProduct() {
        when(cartRepository.findByUserId("uid-1")).thenReturn(Optional.of(cartWith(1, "10.00")));
        when(productClient.findProduct(PRODUCT_ID)).thenReturn(Optional.of(product("12.00", false)));

        CartItemResponse item = cartService.get("uid-1").items().getFirst();

        assertTrue(item.priceChanged());
        assertFalse(item.available());
        assertEquals(new BigDecimal("12.00"), item.currentPrice());
    }

    @Test
    void getStillWorksWhenProductServiceIsDown() {
        when(cartRepository.findByUserId("uid-1")).thenReturn(Optional.of(cartWith(2, "10.00")));
        when(productClient.findProduct(PRODUCT_ID)).thenThrow(new ResourceAccessException("down"));

        CartResponse response = cartService.get("uid-1");

        assertEquals(new BigDecimal("20.00"), response.total());
        assertFalse(response.items().getFirst().priceChanged());
    }

    @Test
    void getWithoutCartReturnsEmptyCart() {
        when(cartRepository.findByUserId("uid-1")).thenReturn(Optional.empty());

        CartResponse response = cartService.get("uid-1");

        assertTrue(response.items().isEmpty());
        assertEquals(BigDecimal.ZERO, response.total());
    }

    @Test
    void updateQuantityOfProductNotInCartIsNotFound() {
        when(cartRepository.findByUserId("uid-1")).thenReturn(Optional.of(new Cart("uid-1")));

        assertThrows(NotFoundException.class, () -> cartService.updateQuantity("uid-1", PRODUCT_ID, 2));
    }

    @Test
    void removeItemDeletesItFromCart() {
        when(cartRepository.findByUserId("uid-1")).thenReturn(Optional.of(cartWith(1, "10.00")));

        CartResponse response = cartService.removeItem("uid-1", PRODUCT_ID);

        assertTrue(response.items().isEmpty());
    }

    @Test
    void clearDeletesCart() {
        Cart cart = cartWith(1, "10.00");
        when(cartRepository.findByUserId("uid-1")).thenReturn(Optional.of(cart));

        cartService.clear("uid-1");

        verify(cartRepository).delete(cart);
    }
}
