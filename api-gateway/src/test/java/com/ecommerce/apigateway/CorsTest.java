package com.ecommerce.apigateway;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/** Frontend-ul ruleaza pe alta origine decat gateway-ul, deci browserul cere header-ele CORS. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"firebase.dev-mode=true", "CORS_ALLOWED_ORIGINS=http://shop.test,http://admin.test"})
class CorsTest {

    private static final String FRONTEND = "http://shop.test";

    @LocalServerPort
    int port;

    WebTestClient client;

    /** Pe portul real: verificarea CORS compara originea cu host-ul cererii, pe care serverul simulat nu-l are. */
    @BeforeEach
    void connectToRealPort() {
        client = WebTestClient.bindToServer().baseUrl("http://localhost:" + port)
                .responseTimeout(Duration.ofSeconds(30)).build();
    }

    @Test
    void preflightFromFrontendIsAcceptedWithoutToken() {
        client.options().uri("/api/orders/checkout")
                .header(HttpHeaders.ORIGIN, FRONTEND)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization, content-type, idempotency-key")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONTEND)
                .expectHeader().value(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS,
                        allowed -> assertThat(allowed).containsIgnoringCase("idempotency-key"));
    }

    @Test
    void patchIsAllowedForCartAndOrders() {
        client.method(HttpMethod.OPTIONS).uri("/api/cart/items/p-1")
                .header(HttpHeaders.ORIGIN, "http://admin.test")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PATCH")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://admin.test");
    }

    /** Fara header-ele CORS pe 401, frontend-ul ar vedea o eroare de retea in loc de "token expirat". */
    @Test
    void unauthorizedResponseIsReadableByTheFrontend() {
        client.get().uri("/api/orders").header(HttpHeaders.ORIGIN, FRONTEND)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONTEND);
    }

    @Test
    void unknownOriginIsRefused() {
        client.options().uri("/api/orders/checkout")
                .header(HttpHeaders.ORIGIN, "http://evil.test")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .exchange()
                .expectStatus().isForbidden()
                .expectHeader().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN);
    }
}
