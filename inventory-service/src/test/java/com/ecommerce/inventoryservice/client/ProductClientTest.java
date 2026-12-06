package com.ecommerce.inventoryservice.client;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ProductClientTest {

    private static final String URL = "http://product-service:8082";

    private MockRestServiceServer server;
    private ProductClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new ProductClient(builder, URL);
    }

    @Test
    void returnsTheSellerOfTheProduct() {
        server.expect(requestTo(URL + "/internal/products/p1"))
                .andRespond(withSuccess("{\"id\":\"p1\",\"sellerId\":\"seller-1\",\"active\":true}", MediaType.APPLICATION_JSON));

        assertEquals(Optional.of("seller-1"), client.findSellerId("p1"));
    }

    /** 400: product-service nu recunoaste id-ul (nu e UUID), deci produsul nu exista. */
    @Test
    void unknownOrMalformedProductIsEmpty() {
        server.expect(requestTo(URL + "/internal/products/p2")).andRespond(withResourceNotFound());
        server.expect(requestTo(URL + "/internal/products/fantoma")).andRespond(withBadRequest());

        assertEquals(Optional.empty(), client.findSellerId("p2"));
        assertEquals(Optional.empty(), client.findSellerId("fantoma"));
    }

    @Test
    void productServiceErrorIsNotTreatedAsMissingProduct() {
        server.expect(requestTo(URL + "/internal/products/p3")).andRespond(withServerError());

        assertThrows(RestClientException.class, () -> client.findSellerId("p3"));
    }
}
