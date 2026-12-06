package com.ecommerce.inventoryservice.web;

import com.ecommerce.inventoryservice.dto.InventoryResponse;
import com.ecommerce.inventoryservice.dto.UpdateStockRequest;
import com.ecommerce.inventoryservice.service.InventoryService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/inventory")
public class InventoryController {

    private final InventoryService inventoryService;

    public InventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @GetMapping("/{productId}")
    public InventoryResponse getStock(@PathVariable String productId) {
        return inventoryService.getStock(productId);
    }

    @PutMapping("/{productId}/stock")
    public InventoryResponse updateStock(
            @PathVariable String productId,
            @RequestHeader(UserHeaders.USER_ID) String userId,
            @RequestHeader(UserHeaders.USER_ROLE) String role,
            @Valid @RequestBody UpdateStockRequest request) {
        return inventoryService.upsertStock(productId, request.stockQuantity(), userId, role);
    }
}