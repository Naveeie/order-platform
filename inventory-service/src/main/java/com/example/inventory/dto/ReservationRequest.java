package com.example.inventory.dto;

import jakarta.validation.constraints.Positive;

public record ReservationRequest(@Positive int quantity) {}
