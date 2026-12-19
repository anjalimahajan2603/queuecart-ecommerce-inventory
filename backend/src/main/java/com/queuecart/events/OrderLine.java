package com.queuecart.events;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderLine(
        UUID productId,
        String sku,
        String productName,
        int quantity,
        BigDecimal unitPrice
) {
}
