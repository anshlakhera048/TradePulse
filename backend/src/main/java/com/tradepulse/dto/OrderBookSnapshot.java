package com.tradepulse.dto;

import java.math.BigDecimal;
import java.util.List;

public record OrderBookSnapshot(
    String symbol,
    List<OrderBookLevel> bids,
    List<OrderBookLevel> asks
) {
    public record OrderBookLevel(
        BigDecimal price,
        BigDecimal quantity,
        int orderCount
    ) {}
}
