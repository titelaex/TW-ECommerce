package com.ecommerce.inventoryservice.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.Optional;

/** Intreaba product-service cui apartine un produs, ca un vanzator sa nu poata seta stocul altuia. */
@Component
public class ProductClient {

    private final RestClient restClient;

    public ProductClient(RestClient.Builder builder, @Value("${product-service.url}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    /** Gol daca produsul nu exista (sau id-ul nu e valid); alte erori arunca RestClientException. */
    public Optional<String> findSellerId(String productId) {
        try {
            return Optional.ofNullable(restClient.get()
                    .uri("/internal/products/{id}", productId)
                    .retrieve()
                    .body(Product.class)).map(Product::sellerId);
        } catch (HttpClientErrorException.NotFound | HttpClientErrorException.BadRequest e) {
            return Optional.empty();
        }
    }

    private record Product(String sellerId) {
    }
}
