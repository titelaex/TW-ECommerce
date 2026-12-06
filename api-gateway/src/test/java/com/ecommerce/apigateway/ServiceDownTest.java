package com.ecommerce.apigateway;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;

/** Ce primeste clientul cand microserviciul din spate e oprit sau blocat. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"firebase.dev-mode=true", "spring.cloud.gateway.server.webflux.httpclient.response-timeout=1s"})
@AutoConfigureWebTestClient(timeout = "30s")
class ServiceDownTest {

    /** Accepta conexiuni, dar nu raspunde niciodata. */
    private static ServerSocket hung;

    @Autowired
    WebTestClient client;

    @DynamicPropertySource
    static void brokenServices(DynamicPropertyRegistry registry) throws IOException {
        hung = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closedPort = socket.getLocalPort();
        }
        registry.add("PRODUCT_SERVICE_URI", () -> "http://127.0.0.1:" + closedPort);
        registry.add("CART_SERVICE_URI", () -> "http://serviciu-inexistent.invalid:8084");
        registry.add("INVENTORY_SERVICE_URI", () -> "http://127.0.0.1:" + hung.getLocalPort());
    }

    @AfterAll
    static void close() throws IOException {
        hung.close();
    }

    @Test
    void stoppedServiceGives503() {
        client.get().uri("/api/products/search").exchange()
                .expectStatus().isEqualTo(503)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().jsonPath("$.status").isEqualTo(503).jsonPath("$.detail").exists();
    }

    @Test
    void containerMissingFromTheNetworkGives503() {
        client.get().uri("/api/cart").header("Authorization", "Bearer dev-token:b:CUSTOMER").exchange()
                .expectStatus().isEqualTo(503);
    }

    @Test
    void hungServiceGives504InsteadOfWaitingForever() {
        client.get().uri("/api/inventory/p-1").exchange().expectStatus().isEqualTo(504);
    }
}
