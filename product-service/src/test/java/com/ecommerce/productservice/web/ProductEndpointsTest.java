package com.ecommerce.productservice.web;

import com.ecommerce.productservice.domain.Product;
import com.ecommerce.productservice.dto.ProductResponse;
import com.ecommerce.productservice.exception.ProductNotFoundException;
import com.ecommerce.productservice.service.CategoryService;
import com.ecommerce.productservice.service.ProductService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.data.util.TypeInformation;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest
class ProductEndpointsTest {

    private static final UUID ID = UUID.randomUUID();

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ProductService productService;

    @MockitoBean
    CategoryService categoryService;

    /** Campurile pe care le citesc cart-service si inventory-service. */
    @Test
    void internalEndpointReturnsInactiveProductsToo() throws Exception {
        when(productService.getForServices(ID)).thenReturn(new ProductResponse(ID, "Cana", null,
                new BigDecimal("25.50"), "seller-1", UUID.randomUUID(), "Casa", List.of(), false, null, null));

        mvc.perform(get("/internal/products/{id}", ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ID.toString()))
                .andExpect(jsonPath("$.title").value("Cana"))
                .andExpect(jsonPath("$.price").value(25.50))
                .andExpect(jsonPath("$.sellerId").value("seller-1"))
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void internalEndpointGives404ForUnknownProduct() throws Exception {
        when(productService.getForServices(ID)).thenThrow(new ProductNotFoundException(ID));

        mvc.perform(get("/internal/products/{id}", ID)).andExpect(status().isNotFound());
    }

    @Test
    void unknownSortFieldIsABadRequestNotAServerError() throws Exception {
        when(productService.search(any(), any(), any(), any(), any()))
                .thenThrow(new PropertyReferenceException("abc", TypeInformation.of(Product.class), List.of()));

        mvc.perform(get("/api/products/search?sort=abc")).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "\"title\":\"Cana\",\"price\":99999999999999",
            "\"title\":\"Cana\",\"price\":10.999",
            "\"title\":\"%LONG%\",\"price\":10",
            "\"title\":\"Cana\",\"price\":10,\"imageUrls\":[null]"})
    void valuesThatDoNotFitTheDatabaseAreRefused(String fields) throws Exception {
        String body = "{" + fields.replace("%LONG%", "x".repeat(256)) + ",\"categoryId\":\"" + ID + "\"}";

        mvc.perform(post("/api/products").header("X-User-Id", "seller-1").header("X-User-Role", "SELLER")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(productService);
    }

    @Test
    void categoryNameThatDoesNotFitTheDatabaseIsRefused() throws Exception {
        mvc.perform(post("/api/categories").header("X-User-Role", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + "x".repeat(256) + "\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(categoryService);
    }
}
