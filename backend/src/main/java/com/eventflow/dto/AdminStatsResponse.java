package com.eventflow.dto;

import java.math.BigDecimal;
import java.util.Map;

public record AdminStatsResponse(
        long totalProducts,
        long activeProducts,
        long lowStockProducts,
        long totalUsers,
        long totalOrders,
        Map<String, Long> ordersByStatus,
        BigDecimal paidRevenue,
        long pendingOutboxEvents,
        long deadLetterEvents
) {
}
