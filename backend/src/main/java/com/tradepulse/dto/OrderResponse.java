package com.tradepulse.dto;

import com.tradepulse.model.OrderSide;
import com.tradepulse.model.OrderStatus;
import com.tradepulse.model.OrderType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record OrderResponse(
    UUID id,
    String symbol,
    OrderSide side,
    OrderType type,
    BigDecimal quantity,
    BigDecimal price,
    BigDecimal filledQuantity,
    BigDecimal avgFillPrice,
    OrderStatus status,
    Instant timestamp
) {}
