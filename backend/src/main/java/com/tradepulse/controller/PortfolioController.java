package com.tradepulse.controller;

import com.tradepulse.dto.PositionResponse;
import com.tradepulse.service.PortfolioService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/portfolio")
public class PortfolioController {

    private final PortfolioService portfolioService;

    public PortfolioController(PortfolioService portfolioService) {
        this.portfolioService = portfolioService;
    }

    @GetMapping("/positions")
    public ResponseEntity<List<PositionResponse>> getAllPositions() {
        return ResponseEntity.ok(portfolioService.getAllPositions());
    }

    @GetMapping("/positions/{symbol}")
    public ResponseEntity<PositionResponse> getPosition(@PathVariable String symbol) {
        return ResponseEntity.ok(portfolioService.getPosition(symbol));
    }
}
