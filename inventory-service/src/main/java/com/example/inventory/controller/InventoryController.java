package com.example.inventory.controller;

import com.example.inventory.dto.ReservationRequest;
import com.example.inventory.dto.StockResponse;
import com.example.inventory.dto.UpdateStockRequest;
import com.example.inventory.service.InventoryService;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/inventory")
public class InventoryController {

    private final InventoryService inventory;

    public InventoryController(InventoryService inventory) {
        this.inventory = inventory;
    }

    @GetMapping("/{sku}")
    public StockResponse get(@PathVariable String sku) {
        return StockResponse.from(inventory.find(sku));
    }

    /** Admin only (enforced in SecurityConfig). Creates the SKU if it does not exist. */
    @PutMapping("/{sku}")
    public StockResponse update(@PathVariable String sku, @Valid @RequestBody UpdateStockRequest request) {
        return StockResponse.from(inventory.update(sku, request.quantity(), request.priceCents()));
    }

    @Operation(summary = "Hold stock for an order",
            description = "Places a hold that expires after 15 minutes unless it is confirmed. The Idempotency-Key "
                    + "is the order id. A repeat with the same key and body succeeds without taking stock again, "
                    + "but only while the hold is still live.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Stock held, or already held for this key"),
            @ApiResponse(responseCode = "400", description = "Missing or invalid Idempotency-Key"),
            @ApiResponse(responseCode = "404", description = "Unknown SKU"),
            @ApiResponse(responseCode = "409", description = "Insufficient stock"),
            @ApiResponse(responseCode = "410", description = "This key's hold expired and its stock was released"),
            @ApiResponse(responseCode = "422", description = "The Idempotency-Key was used for a different reservation")
    })
    @PostMapping("/{sku}/reservations")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reserve(@PathVariable String sku,
                        @Parameter(description = "The order id.", required = true)
                        @RequestHeader("Idempotency-Key") String idempotencyKey,
                        @Valid @RequestBody ReservationRequest request) {
        inventory.reserve(sku, request.quantity(), idempotencyKey);
    }

    @Operation(summary = "Confirm a hold",
            description = "Makes a hold permanent, so its stock is no longer released. Safe to repeat.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Confirmed, or already confirmed"),
            @ApiResponse(responseCode = "404", description = "No reservation with this key"),
            @ApiResponse(responseCode = "410", description = "The hold expired or was released first. Do not confirm the order.")
    })
    @PostMapping("/reservations/{key}/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirm(@PathVariable String key) {
        inventory.confirm(key);
    }
}
