package com.tradepulse.config;

import com.tradepulse.dto.OrderRequest;
import com.tradepulse.model.OrderSide;
import com.tradepulse.model.OrderType;
import com.tradepulse.service.OrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import java.math.BigDecimal;

@Configuration
@Profile("demo")
public class SampleDataLoader {

    private static final Logger log = LoggerFactory.getLogger(SampleDataLoader.class);

    @Bean
    CommandLineRunner loadSampleData(OrderService orderService) {
        return args -> {
            log.info("Loading sample data for demo mode...");

            // Seed order book with limit orders
            String[] symbols = {"AAPL", "TSLA", "GOOGL", "MSFT"};
            double[] basePrices = {175.50, 245.80, 141.20, 415.60};

            for (int i = 0; i < symbols.length; i++) {
                String symbol = symbols[i];
                double basePrice = basePrices[i];

                // Create bid side (buy orders below market)
                for (int j = 1; j <= 5; j++) {
                    double price = basePrice - (j * 0.50);
                    int qty = 10 + (j * 5);
                    orderService.placeOrder(new OrderRequest(
                            symbol, OrderSide.BUY, OrderType.LIMIT,
                            BigDecimal.valueOf(qty), BigDecimal.valueOf(price)
                    ));
                }

                // Create ask side (sell orders above market)
                for (int j = 1; j <= 5; j++) {
                    double price = basePrice + (j * 0.50);
                    int qty = 10 + (j * 5);
                    orderService.placeOrder(new OrderRequest(
                            symbol, OrderSide.SELL, OrderType.LIMIT,
                            BigDecimal.valueOf(qty), BigDecimal.valueOf(price)
                    ));
                }
            }

            log.info("Sample data loaded: {} limit orders seeded across {} symbols",
                    symbols.length * 10, symbols.length);
        };
    }
}
