package com.eventflow.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.UUID;

public record AddToCartRequest(
        @NotNull UUID productId,
        @NotNull @Positive @Max(100) Integer quantity
) {
}
