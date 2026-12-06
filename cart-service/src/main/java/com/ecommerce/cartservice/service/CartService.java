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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Cosul utilizatorului. Pretul si numele vin mereu din product-service, nu de la client. */
@Service
public class CartService {

    /** Limita fixa per produs, pana exista inventory-service cu stocul real. */
    public static final int MAX_QUANTITY = 99;

    private final CartRepository cartRepository;
    private final ProductClient productClient;

    public CartService(CartRepository cartRepository, ProductClient productClient) {
        this.cartRepository = cartRepository;
        this.productClient = productClient;
    }

    @Transactional(readOnly = true)
    public CartResponse get(String userId) {
        return cartRepository.findByUserId(userId)
                .map(this::toResponse)
                .orElseGet(() -> new CartResponse(userId, List.of(), BigDecimal.ZERO, null));
    }

    @Transactional
    public CartResponse addItem(String userId, AddItemRequest request) {
        ProductInfo product = productClient.findProduct(request.productId())
                .orElseThrow(() -> new NotFoundException("Produsul " + request.productId() + " nu exista"));
        if (!product.active()) {
            throw new ConflictException("Produsul " + request.productId() + " nu mai este disponibil");
        }
        Cart cart = cartRepository.findByUserId(userId).orElseGet(() -> new Cart(userId));
        CartItem item = cart.findItem(product.id()).orElseGet(() -> {
            CartItem created = new CartItem(cart, product.id());
            cart.addItem(created);
            return created;
        });
        // produs deja in cos: cantitatile se aduna, iar pretul/numele se actualizeaza
        int quantity = item.getQuantity() + request.quantity();
        if (quantity > MAX_QUANTITY) {
            throw new ConflictException("Cantitatea maxima per produs este " + MAX_QUANTITY);
        }
        item.setQuantity(quantity);
        item.setName(product.title());
        item.setPrice(product.price());
        item.setSellerId(product.sellerId());
        cart.touch();
        return toResponse(cartRepository.save(cart));
    }

    @Transactional
    public CartResponse updateQuantity(String userId, UUID productId, int quantity) {
        Cart cart = find(userId);
        findItem(cart, productId).setQuantity(quantity);
        cart.touch();
        return toResponse(cart);
    }

    @Transactional
    public CartResponse removeItem(String userId, UUID productId) {
        Cart cart = find(userId);
        cart.getItems().remove(findItem(cart, productId));
        cart.touch();
        return toResponse(cart);
    }

    /** Golirea cosului (de catre utilizator sau de order-service dupa plata). */
    @Transactional
    public void clear(String userId) {
        cartRepository.findByUserId(userId).ifPresent(cartRepository::delete);
    }

    private Cart find(String userId) {
        return cartRepository.findByUserId(userId)
                .orElseThrow(() -> new NotFoundException("Cosul este gol"));
    }

    private static CartItem findItem(Cart cart, UUID productId) {
        return cart.findItem(productId)
                .orElseThrow(() -> new NotFoundException("Produsul " + productId + " nu este in cos"));
    }

    private CartResponse toResponse(Cart cart) {
        List<CartItemResponse> items = cart.getItems().stream().map(this::toItemResponse).toList();
        BigDecimal total = items.stream()
                .map(CartItemResponse::subtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CartResponse(cart.getUserId(), items, total, cart.getUpdatedAt());
    }

    /** Marcheaza produsele care si-au schimbat pretul sau nu mai sunt active. */
    private CartItemResponse toItemResponse(CartItem item) {
        boolean available = true;
        BigDecimal currentPrice = item.getPrice();
        try {
            Optional<ProductInfo> product = productClient.findProduct(item.getProductId());
            available = product.map(ProductInfo::active).orElse(false);
            if (product.isPresent()) {
                currentPrice = product.get().price();
            }
        } catch (RestClientException e) {
            // product-service picat: afisam cosul cu datele salvate, fara marcaje
        }
        BigDecimal subtotal = item.getPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
        return new CartItemResponse(item.getProductId(), item.getSellerId(), item.getName(), item.getPrice(),
                item.getQuantity(), subtotal, available, currentPrice.compareTo(item.getPrice()) != 0, currentPrice);
    }
}
