package com.ecommerce.apigateway;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Gateway complet, cu microserviciile inlocuite de un server HTTP fals (din JDK):
 * verifica ce ajunge efectiv in microserviciu dupa rutare.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "firebase.dev-mode=true")
// Prima cerere prin gateway (pool de conexiuni, class loading) poate depasi 5s, limita implicita, pe o masina incarcata.
@AutoConfigureWebTestClient(timeout = "30s")
class RoutingToServicesTest {

    private static final String BUYER_TOKEN = "Bearer dev-token:buyer-1:CUSTOMER";

    private static HttpServer backend;

    /** Ultima cerere primita de "microserviciu": cale + header-ele de identitate. */
    private static final Map<String, String> received = new ConcurrentHashMap<>();

    @Autowired
    WebTestClient client;

    @DynamicPropertySource
    static void pointRoutesToFakeBackend(DynamicPropertyRegistry registry) throws IOException {
        backend = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        backend.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            received.put("path", exchange.getRequestURI().getPath());
            received.put("method", exchange.getRequestMethod());
            putIfPresent("userId", exchange.getRequestHeaders().getFirst("X-User-Id"));
            putIfPresent("role", exchange.getRequestHeaders().getFirst("X-User-Role"));
            byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        backend.start();

        String uri = "http://127.0.0.1:" + backend.getAddress().getPort();
        registry.add("USER_SERVICE_URI", () -> uri);
        registry.add("PRODUCT_SERVICE_URI", () -> uri);
        registry.add("CART_SERVICE_URI", () -> uri);
        registry.add("INVENTORY_SERVICE_URI", () -> uri);
        registry.add("ORDER_SERVICE_URI", () -> uri);
        registry.add("PAYMENT_SERVICE_URI", () -> uri);
        registry.add("NOTIFICATION_SERVICE_URI", () -> uri);
    }

    private static void putIfPresent(String key, String value) {
        if (value != null) {
            received.put(key, value);
        }
    }

    @AfterAll
    static void stopBackend() {
        backend.stop(0);
    }

    @BeforeEach
    void clearReceived() {
        received.clear();
    }

    @Test
    void paymentsAreRoutedWithIdentityFromTokenNotFromClient() {
        client.get().uri("/api/payments/my-history")
                .header("Authorization", BUYER_TOKEN)
                .header("X-User-Id", "hacker")
                .header("X-User-Role", "ADMIN")
                .exchange()
                .expectStatus().isOk();

        assertThat(received)
                .containsEntry("path", "/api/payments/my-history")
                .containsEntry("userId", "buyer-1")
                .containsEntry("role", "CUSTOMER");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/orders", "/api/orders/123/cancel", "/api/payments/abc",
            "/api/notifications/unread-count", "/api/products/mine", "/api/categories/roots", "/api/inventory/p-1",
            "/api/cart", "/api/cart/items/p-1", "/api/users/me", "/api/users/me/addresses"})
    void everyServiceHasARoute(String path) {
        client.get().uri(path).header("Authorization", BUYER_TOKEN)
                .exchange()
                .expectStatus().isOk();

        assertThat(received).containsEntry("path", path);
    }

    @Test
    void catalogIsPublicForReadingButWithoutIdentity() {
        client.get().uri("/api/products/search?q=laptop").exchange().expectStatus().isOk();

        assertThat(received).containsEntry("path", "/api/products/search").doesNotContainKey("userId");
    }

    @Test
    void sellerProductsCarryTheSellerIdentity() {
        client.get().uri("/api/products/mine")
                .header("Authorization", "Bearer dev-token:seller-1:SELLER")
                .exchange()
                .expectStatus().isOk();

        assertThat(received)
                .containsEntry("path", "/api/products/mine")
                .containsEntry("userId", "seller-1")
                .containsEntry("role", "SELLER");
    }

    @Test
    void stockIsPublicForReadingButWithoutIdentity() {
        client.get().uri("/api/inventory/p-1").exchange().expectStatus().isOk();

        assertThat(received).containsEntry("path", "/api/inventory/p-1").doesNotContainKey("userId");
    }

    @Test
    void stockUpdateCarriesTheSellerIdentity() {
        client.put().uri("/api/inventory/p-1/stock")
                .header("Authorization", "Bearer dev-token:seller-1:SELLER")
                .header("Content-Type", "application/json")
                .bodyValue("{\"stockQuantity\":5}")
                .exchange()
                .expectStatus().isOk();

        assertThat(received)
                .containsEntry("method", "PUT")
                .containsEntry("path", "/api/inventory/p-1/stock")
                .containsEntry("userId", "seller-1")
                .containsEntry("role", "SELLER");
    }

    @Test
    void stockUpdateNeedsToken() {
        client.put().uri("/api/inventory/p-1/stock").exchange().expectStatus().isUnauthorized();

        assertThat(received).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/cart", "/api/users/me", "/api/users/me/addresses"})
    void cartAndProfileNeedToken(String path) {
        client.get().uri(path).exchange().expectStatus().isUnauthorized();

        assertThat(received).isEmpty();
    }

    @Test
    void writingToCatalogNeedsToken() {
        client.post().uri("/api/products").exchange().expectStatus().isUnauthorized();

        assertThat(received).isEmpty();
    }

    @Test
    void pathWithoutRouteIs404() {
        client.get().uri("/api/inexistent").header("Authorization", BUYER_TOKEN)
                .exchange()
                .expectStatus().isNotFound();

        assertThat(received).isEmpty();
    }
}
