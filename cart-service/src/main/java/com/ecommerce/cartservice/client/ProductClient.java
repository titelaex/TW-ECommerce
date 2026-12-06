package com.ecommerce.cartservice.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.Optional;
import java.util.UUID;

/** Apeleaza product-service ca pretul si numele sa nu vina de la client. */
@Component
public class ProductClient {

    private final RestClient restClient;

    public ProductClient(RestClient.Builder builder, @Value("${product-service.url}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    /** Gol daca produsul nu exista; alte erori (serviciu picat) arunca RestClientException. */
    public Optional<ProductInfo> findProduct(UUID productId) {
        try {
            return Optional.ofNullable(restClient.get()
                    .uri("/internal/products/{id}", productId)
                    .retrieve()
                    .body(ProductInfo.class));
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        }
    }
}
