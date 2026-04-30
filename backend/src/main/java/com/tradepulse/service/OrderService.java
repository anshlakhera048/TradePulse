package com.tradepulse.service;

import com.tradepulse.dto.OrderRequest;
import com.tradepulse.dto.OrderResponse;
import com.tradepulse.model.Order;
import com.tradepulse.model.OrderStatus;
import com.tradepulse.model.OrderType;
import com.tradepulse.model.Trade;
import com.tradepulse.repository.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository orderRepository;
    private final MatchingEngine matchingEngine;
    private final MarketDataSimulator marketDataSimulator;
    private final SimpMessagingTemplate messagingTemplate;

    public OrderService(OrderRepository orderRepository,
                        MatchingEngine matchingEngine,
                        MarketDataSimulator marketDataSimulator,
                        SimpMessagingTemplate messagingTemplate) {
        this.orderRepository = orderRepository;
        this.matchingEngine = matchingEngine;
        this.marketDataSimulator = marketDataSimulator;
        this.messagingTemplate = messagingTemplate;
    }

    @Transactional
    public OrderResponse placeOrder(OrderRequest request) {
        // Validate market order has no price, limit order requires price
        if (request.type() == OrderType.LIMIT && (request.price() == null || request.price().compareTo(BigDecimal.ZERO) <= 0)) {
            throw new IllegalArgumentException("Limit orders must have a positive price");
        }

        // Validate symbol exists
        if (marketDataSimulator.getCurrentPrice(request.symbol()) == null) {
            throw new IllegalArgumentException("Unknown symbol: " + request.symbol());
        }

        Order order = new Order();
        order.setSymbol(request.symbol());
        order.setSide(request.side());
        order.setType(request.type());
        order.setQuantity(request.quantity());
        order.setPrice(request.type() == OrderType.MARKET ? marketDataSimulator.getCurrentPrice(request.symbol()) : request.price());
        order.setStatus(OrderStatus.PENDING);
        order.setTimestamp(Instant.now());
        order.setFilledQuantity(BigDecimal.ZERO);
        order.setAvgFillPrice(BigDecimal.ZERO);

        order = orderRepository.save(order);

        log.info("Order placed: {} {} {} {} @ {}",
                order.getId(), order.getSide(), order.getSymbol(), order.getQuantity(), order.getPrice());

        // Submit to matching engine
        List<Trade> trades = matchingEngine.submitOrder(order);

        // Persist updated order
        order = orderRepository.save(order);

        OrderResponse response = toResponse(order);

        // Broadcast order update
        messagingTemplate.convertAndSend("/topic/orders", response);

        return response;
    }

    public List<OrderResponse> getAllOrders() {
        return orderRepository.findAllByOrderByTimestampDesc().stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    public List<OrderResponse> getOrdersBySymbol(String symbol) {
        return orderRepository.findBySymbolOrderByTimestampDesc(symbol).stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    public OrderResponse getOrder(UUID id) {
        return orderRepository.findById(id)
                .map(this::toResponse)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + id));
    }

    @Transactional
    public OrderResponse cancelOrder(UUID id) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + id));

        if (order.getStatus() == OrderStatus.FILLED || order.getStatus() == OrderStatus.CANCELLED) {
            throw new IllegalStateException("Cannot cancel order in state: " + order.getStatus());
        }

        order.setStatus(OrderStatus.CANCELLED);
        order = orderRepository.save(order);

        OrderResponse response = toResponse(order);
        messagingTemplate.convertAndSend("/topic/orders", response);

        return response;
    }

    private OrderResponse toResponse(Order order) {
        return new OrderResponse(
                order.getId(),
                order.getSymbol(),
                order.getSide(),
                order.getType(),
                order.getQuantity(),
                order.getPrice(),
                order.getFilledQuantity(),
                order.getAvgFillPrice(),
                order.getStatus(),
                order.getTimestamp()
        );
    }
}
