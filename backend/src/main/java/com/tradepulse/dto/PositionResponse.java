package com.tradepulse.dto;

import java.math.BigDecimal;

public record PositionResponse(
    String symbol,
    BigDecimal quantity,
    BigDecimal avgCost,
    BigDecimal currentPrice,
    BigDecimal unrealizedPnl,
    BigDecimal realizedPnl,
    BigDecimal totalPnl
) {}
