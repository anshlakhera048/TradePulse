package com.tradepulse.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;

@Configuration
@ConfigurationProperties(prefix = "tradepulse.market")
public class MarketProperties {

    private List<String> symbols;
    private int tickIntervalMs = 200;
    private Map<String, Double> initialPrices;

    public List<String> getSymbols() {
        return symbols;
    }

    public void setSymbols(List<String> symbols) {
        this.symbols = symbols;
    }

    public int getTickIntervalMs() {
        return tickIntervalMs;
    }

    public void setTickIntervalMs(int tickIntervalMs) {
        this.tickIntervalMs = tickIntervalMs;
    }

    public Map<String, Double> getInitialPrices() {
        return initialPrices;
    }

    public void setInitialPrices(Map<String, Double> initialPrices) {
        this.initialPrices = initialPrices;
    }
}
