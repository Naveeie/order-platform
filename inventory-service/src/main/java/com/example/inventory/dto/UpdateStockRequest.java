package com.example.inventory.dto;

import jakarta.validation.constraints.Min;

public record UpdateStockRequest(@Min(0) int quantity, @Min(0) int priceCents) {}
