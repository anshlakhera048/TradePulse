package com.tradepulse.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record MarketTick(
    String symbol,
    BigDecimal price,
    BigDecimal previousPrice,
    BigDecimal changePercent,
    long volume,
    Instant timestamp
) {}
