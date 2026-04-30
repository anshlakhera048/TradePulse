package com.tradepulse.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TradeResponse(
    UUID id,
    String symbol,
    UUID buyOrderId,
    UUID sellOrderId,
    BigDecimal price,
    BigDecimal quantity,
    Instant timestamp
) {}
