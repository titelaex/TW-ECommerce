package com.ecommerce.inventoryservice.service;

import com.ecommerce.inventoryservice.client.ProductClient;
import com.ecommerce.inventoryservice.domain.InventoryItem;
import com.ecommerce.inventoryservice.dto.InventoryResponse;
import com.ecommerce.inventoryservice.exception.ForbiddenException;
import com.ecommerce.inventoryservice.exception.InvalidStockException;
import com.ecommerce.inventoryservice.exception.InventoryNotFoundException;
import com.ecommerce.inventoryservice.exception.ProductNotFoundException;
import com.ecommerce.inventoryservice.repository.InventoryItemRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static com.ecommerce.inventoryservice.web.UserHeaders.ROLE_ADMIN;
import static com.ecommerce.inventoryservice.web.UserHeaders.ROLE_CUSTOMER;
import static com.ecommerce.inventoryservice.web.UserHeaders.ROLE_SELLER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock
    private InventoryItemRepository inventoryItemRepository;

    @Mock
    private ProductClient productClient;

    @InjectMocks
    private InventoryService inventoryService;

    @Test
    void getStockReturnsInventoryOrThrowsNotFound() {
        InventoryItem item = new InventoryItem("prod-1", "seller-1", 10);
        item.reserve(3);
        when(inventoryItemRepository.findByProductId("prod-1")).thenReturn(Optional.of(item));
        when(inventoryItemRepository.findByProductId("missing")).thenReturn(Optional.empty());

        InventoryResponse response = inventoryService.getStock("prod-1");
        assertEquals(10, response.stockQuantity());
        assertEquals(3, response.reservedQuantity());
        assertEquals(7, response.availableQuantity());

        assertThrows(InventoryNotFoundException.class, () -> inventoryService.getStock("missing"));
    }

    @Test
    void upsertStockCreatesNewItemForSeller() {
        when(productClient.findSellerId("prod-1")).thenReturn(Optional.of("seller-1"));
        when(inventoryItemRepository.findByProductIdForUpdate("prod-1")).thenReturn(Optional.empty());
        when(inventoryItemRepository.save(any(InventoryItem.class))).thenAnswer(inv -> inv.getArgument(0));

        InventoryResponse response = inventoryService.upsertStock("prod-1", 15, "seller-1", ROLE_SELLER);

        assertEquals("prod-1", response.productId());
        assertEquals("seller-1", response.sellerId());
        assertEquals(15, response.stockQuantity());
        assertEquals(15, response.availableQuantity());
    }

    @Test
    void upsertStockUpdatesExistingItemForOwnerOrAdmin() {
        when(productClient.findSellerId("prod-1")).thenReturn(Optional.of("seller-1"));
        InventoryItem existing = new InventoryItem("prod-1", "seller-1", 10);
        when(inventoryItemRepository.findByProductIdForUpdate("prod-1")).thenReturn(Optional.of(existing));
        when(inventoryItemRepository.save(any(InventoryItem.class))).thenAnswer(inv -> inv.getArgument(0));

        InventoryResponse updatedByOwner = inventoryService.upsertStock("prod-1", 25, "seller-1", ROLE_SELLER);
        assertEquals(25, updatedByOwner.stockQuantity());

        InventoryResponse updatedByAdmin = inventoryService.upsertStock("prod-1", 30, "admin-1", ROLE_ADMIN);
        assertEquals(30, updatedByAdmin.stockQuantity());
    }

    @Test
    void stockCreatedByAdminBelongsToTheProductOwner() {
        when(productClient.findSellerId("prod-1")).thenReturn(Optional.of("seller-1"));
        when(inventoryItemRepository.findByProductIdForUpdate("prod-1")).thenReturn(Optional.empty());
        when(inventoryItemRepository.save(any(InventoryItem.class))).thenAnswer(inv -> inv.getArgument(0));

        assertEquals("seller-1", inventoryService.upsertStock("prod-1", 5, "admin-1", ROLE_ADMIN).sellerId());
    }

    /** Randuri create inainte de verificare de catre alt vanzator: proprietarul real isi recapata stocul. */
    @Test
    void ownerRecoversStockTakenByAnotherSeller() {
        InventoryItem hijacked = new InventoryItem("prod-1", "seller-2", 999);
        when(productClient.findSellerId("prod-1")).thenReturn(Optional.of("seller-1"));
        when(inventoryItemRepository.findByProductIdForUpdate("prod-1")).thenReturn(Optional.of(hijacked));
        when(inventoryItemRepository.save(any(InventoryItem.class))).thenAnswer(inv -> inv.getArgument(0));

        InventoryResponse response = inventoryService.upsertStock("prod-1", 5, "seller-1", ROLE_SELLER);

        assertEquals("seller-1", response.sellerId());
        assertEquals(5, response.stockQuantity());
    }

    @Test
    void upsertStockRejectsUnknownProduct() {
        when(productClient.findSellerId("fantoma")).thenReturn(Optional.empty());

        assertThrows(ProductNotFoundException.class, () ->
                inventoryService.upsertStock("fantoma", 5, "seller-1", ROLE_SELLER));
    }

    @Test
    void upsertStockRejectsCustomer() {
        assertThrows(ForbiddenException.class, () ->
                inventoryService.upsertStock("prod-1", 10, "cust-1", ROLE_CUSTOMER));
    }

    @Test
    void upsertStockRejectsDifferentSeller() {
        when(productClient.findSellerId("prod-1")).thenReturn(Optional.of("seller-1"));

        assertThrows(ForbiddenException.class, () ->
                inventoryService.upsertStock("prod-1", 20, "seller-2", ROLE_SELLER));
    }

    @Test
    void upsertStockRejectsQuantityBelowReserved() {
        when(productClient.findSellerId("prod-1")).thenReturn(Optional.of("seller-1"));
        InventoryItem existing = new InventoryItem("prod-1", "seller-1", 10);
        existing.reserve(6);
        when(inventoryItemRepository.findByProductIdForUpdate("prod-1")).thenReturn(Optional.of(existing));

        assertThrows(InvalidStockException.class, () ->
                inventoryService.upsertStock("prod-1", 4, "seller-1", ROLE_SELLER));
    }
}