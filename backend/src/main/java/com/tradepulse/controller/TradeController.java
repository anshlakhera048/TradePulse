package com.tradepulse.controller;

import com.tradepulse.dto.TradeResponse;
import com.tradepulse.model.Trade;
import com.tradepulse.service.TradeService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/trades")
public class TradeController {

    private final TradeService tradeService;

    public TradeController(TradeService tradeService) {
        this.tradeService = tradeService;
    }

    @GetMapping
    public ResponseEntity<List<TradeResponse>> getTrades(
            @RequestParam(required = false) String symbol,
            @RequestParam(defaultValue = "50") int limit) {
        List<Trade> trades = symbol != null
                ? tradeService.getRecentTrades(symbol, limit)
                : tradeService.getAllTrades().stream().limit(limit).toList();

        List<TradeResponse> response = trades.stream()
                .map(t -> new TradeResponse(t.getId(), t.getSymbol(), t.getBuyOrderId(),
                        t.getSellOrderId(), t.getPrice(), t.getQuantity(), t.getTimestamp()))
                .collect(Collectors.toList());

        return ResponseEntity.ok(response);
    }
}
