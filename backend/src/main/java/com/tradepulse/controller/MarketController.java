package com.tradepulse.controller;

import com.tradepulse.dto.MarketTick;
import com.tradepulse.dto.OrderBookSnapshot;
import com.tradepulse.service.MarketDataSimulator;
import com.tradepulse.service.MatchingEngine;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.Map;

@RestController
@RequestMapping("/api/market")
public class MarketController {

    private final MarketDataSimulator marketDataSimulator;
    private final MatchingEngine matchingEngine;

    public MarketController(MarketDataSimulator marketDataSimulator, MatchingEngine matchingEngine) {
        this.marketDataSimulator = marketDataSimulator;
        this.matchingEngine = matchingEngine;
    }

    @GetMapping("/prices")
    public ResponseEntity<Map<String, BigDecimal>> getAllPrices() {
        return ResponseEntity.ok(marketDataSimulator.getAllPrices());
    }

    @GetMapping("/prices/{symbol}")
    public ResponseEntity<BigDecimal> getPrice(@PathVariable String symbol) {
        BigDecimal price = marketDataSimulator.getCurrentPrice(symbol);
        if (price == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(price);
    }

    @GetMapping("/orderbook/{symbol}")
    public ResponseEntity<OrderBookSnapshot> getOrderBook(@PathVariable String symbol) {
        return ResponseEntity.ok(matchingEngine.getOrderBookSnapshot(symbol));
    }
}
