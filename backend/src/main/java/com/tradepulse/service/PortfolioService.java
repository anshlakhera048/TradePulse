package com.tradepulse.service;

import com.tradepulse.dto.PositionResponse;
import com.tradepulse.model.OrderSide;
import com.tradepulse.model.Position;
import com.tradepulse.repository.PositionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class PortfolioService {

    private static final Logger log = LoggerFactory.getLogger(PortfolioService.class);

    private final PositionRepository positionRepository;
    private final MarketDataSimulator marketDataSimulator;

    public PortfolioService(PositionRepository positionRepository, MarketDataSimulator marketDataSimulator) {
        this.positionRepository = positionRepository;
        this.marketDataSimulator = marketDataSimulator;
    }

    @Transactional
    public void updatePosition(String symbol, OrderSide side, BigDecimal quantity, BigDecimal price) {
        Position position = positionRepository.findBySymbol(symbol)
                .orElseGet(() -> {
                    Position p = new Position();
                    p.setSymbol(symbol);
                    p.setQuantity(BigDecimal.ZERO);
                    p.setAvgCost(BigDecimal.ZERO);
                    p.setRealizedPnl(BigDecimal.ZERO);
                    return p;
                });

        if (side == OrderSide.BUY) {
            // Buying: increase position, update avg cost
            BigDecimal totalCost = position.getAvgCost().multiply(position.getQuantity())
                    .add(price.multiply(quantity));
            BigDecimal newQuantity = position.getQuantity().add(quantity);

            if (newQuantity.compareTo(BigDecimal.ZERO) > 0) {
                position.setAvgCost(totalCost.divide(newQuantity, 8, RoundingMode.HALF_UP));
            }
            position.setQuantity(newQuantity);
        } else {
            // Selling: decrease position, realize PnL
            BigDecimal realizedPnl = price.subtract(position.getAvgCost()).multiply(quantity);
            position.setRealizedPnl(position.getRealizedPnl().add(realizedPnl));
            position.setQuantity(position.getQuantity().subtract(quantity));

            // If position went negative (short selling), update avg cost
            if (position.getQuantity().compareTo(BigDecimal.ZERO) < 0) {
                position.setAvgCost(price);
            }
        }

        positionRepository.save(position);
        log.debug("Position updated: {} qty={} avgCost={}", symbol, position.getQuantity(), position.getAvgCost());
    }

    public List<PositionResponse> getAllPositions() {
        return positionRepository.findAll().stream()
                .filter(p -> p.getQuantity().compareTo(BigDecimal.ZERO) != 0)
                .map(this::toPositionResponse)
                .collect(Collectors.toList());
    }

    public PositionResponse getPosition(String symbol) {
        return positionRepository.findBySymbol(symbol)
                .map(this::toPositionResponse)
                .orElse(new PositionResponse(symbol, BigDecimal.ZERO, BigDecimal.ZERO,
                        marketDataSimulator.getCurrentPrice(symbol),
                        BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
    }

    private PositionResponse toPositionResponse(Position position) {
        BigDecimal currentPrice = marketDataSimulator.getCurrentPrice(position.getSymbol());
        if (currentPrice == null) {
            currentPrice = position.getAvgCost();
        }

        BigDecimal unrealizedPnl = currentPrice.subtract(position.getAvgCost())
                .multiply(position.getQuantity());

        BigDecimal totalPnl = unrealizedPnl.add(position.getRealizedPnl());

        return new PositionResponse(
                position.getSymbol(),
                position.getQuantity(),
                position.getAvgCost(),
                currentPrice,
                unrealizedPnl,
                position.getRealizedPnl(),
                totalPnl
        );
    }
}
