package com.tradepulse.dto;

import com.tradepulse.model.OrderSide;
import com.tradepulse.model.OrderType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record OrderRequest(
    @NotBlank @Size(max = 10) String symbol,
    @NotNull OrderSide side,
    @NotNull OrderType type,
    @NotNull @DecimalMin("0.0001") BigDecimal quantity,
    BigDecimal price
) {}
