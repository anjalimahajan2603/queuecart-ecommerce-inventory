package com.eventflow.dto;

import java.math.BigDecimal;
import java.util.List;

public record CartResponse(
        List<CartItemResponse> items,
        int totalItems,
        BigDecimal totalAmount,
        String currency
) {
    public static CartResponse of(List<CartItemResponse> items, BigDecimal totalAmount) {
        int totalItems = items.stream().mapToInt(CartItemResponse::quantity).sum();
        return new CartResponse(items, totalItems, totalAmount, "USD");
    }
}
