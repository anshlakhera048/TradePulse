package com.tradepulse.service;

import com.tradepulse.config.MarketProperties;
import com.tradepulse.dto.MarketTick;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class MarketDataSimulator {

    private static final Logger log = LoggerFactory.getLogger(MarketDataSimulator.class);

    private final SimpMessagingTemplate messagingTemplate;
    private final MarketProperties marketProperties;
    private final ConcurrentHashMap<String, BigDecimal> currentPrices = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> volumes = new ConcurrentHashMap<>();

    public MarketDataSimulator(SimpMessagingTemplate messagingTemplate, MarketProperties marketProperties) {
        this.messagingTemplate = messagingTemplate;
        this.marketProperties = marketProperties;
    }

    @PostConstruct
    public void init() {
        Map<String, Double> initialPrices = marketProperties.getInitialPrices();
        if (initialPrices != null) {
            initialPrices.forEach((symbol, price) -> {
                currentPrices.put(symbol, BigDecimal.valueOf(price));
                volumes.put(symbol, 0L);
            });
        }
        log.info("Market data simulator initialized with {} symbols", currentPrices.size());
    }

    @Scheduled(fixedDelayString = "${tradepulse.market.tick-interval-ms:200}")
    public void generateTicks() {
        currentPrices.forEach((symbol, currentPrice) -> {
            BigDecimal previousPrice = currentPrice;
            BigDecimal newPrice = simulatePriceMovement(currentPrice, symbol);
            currentPrices.put(symbol, newPrice);

            long volume = ThreadLocalRandom.current().nextLong(100, 50000);
            volumes.merge(symbol, volume, Long::sum);

            BigDecimal changePercent = newPrice.subtract(previousPrice)
                    .divide(previousPrice, 6, RoundingMode.HALF_UP)
                    .multiply(BigDecimal.valueOf(100));

            MarketTick tick = new MarketTick(
                    symbol,
                    newPrice,
                    previousPrice,
                    changePercent,
                    volume,
                    Instant.now()
            );

            messagingTemplate.convertAndSend("/topic/market", tick);
            messagingTemplate.convertAndSend("/topic/market/" + symbol, tick);
        });
    }

    private BigDecimal simulatePriceMovement(BigDecimal currentPrice, String symbol) {
        // Geometric Brownian Motion approximation
        double volatility = getVolatility(symbol);
        double drift = 0.0001; // slight upward bias
        double random = ThreadLocalRandom.current().nextGaussian();
        double percentChange = drift + volatility * random;

        // Clamp extreme moves
        percentChange = Math.max(-0.02, Math.min(0.02, percentChange));

        BigDecimal change = currentPrice.multiply(BigDecimal.valueOf(percentChange));
        BigDecimal newPrice = currentPrice.add(change);

        // Ensure price doesn't go negative
        if (newPrice.compareTo(BigDecimal.valueOf(0.01)) < 0) {
            newPrice = BigDecimal.valueOf(0.01);
        }

        return newPrice.setScale(2, RoundingMode.HALF_UP);
    }

    private double getVolatility(String symbol) {
        // Crypto assets have higher volatility
        if (symbol.endsWith("USD") && (symbol.startsWith("BTC") || symbol.startsWith("ETH"))) {
            return 0.005;
        }
        return 0.002;
    }

    public BigDecimal getCurrentPrice(String symbol) {
        return currentPrices.get(symbol);
    }

    public Map<String, BigDecimal> getAllPrices() {
        return Map.copyOf(currentPrices);
    }
}
