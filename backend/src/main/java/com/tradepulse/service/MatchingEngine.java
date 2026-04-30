package com.tradepulse.service;

import com.tradepulse.dto.OrderBookSnapshot;
import com.tradepulse.dto.OrderBookSnapshot.OrderBookLevel;
import com.tradepulse.model.Order;
import com.tradepulse.model.OrderSide;
import com.tradepulse.model.OrderStatus;
import com.tradepulse.model.OrderType;
import com.tradepulse.model.Trade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

@Service
public class MatchingEngine {

    private static final Logger log = LoggerFactory.getLogger(MatchingEngine.class);

    // Price-time priority: bids sorted descending, asks sorted ascending
    private final ConcurrentHashMap<String, TreeMap<BigDecimal, LinkedList<Order>>> bidBooks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, TreeMap<BigDecimal, LinkedList<Order>>> askBooks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ReentrantLock> symbolLocks = new ConcurrentHashMap<>();

    private final SimpMessagingTemplate messagingTemplate;
    private final MarketDataSimulator marketDataSimulator;
    private final TradeService tradeService;
    private final PortfolioService portfolioService;

    public MatchingEngine(SimpMessagingTemplate messagingTemplate,
                          MarketDataSimulator marketDataSimulator,
                          TradeService tradeService,
                          PortfolioService portfolioService) {
        this.messagingTemplate = messagingTemplate;
        this.marketDataSimulator = marketDataSimulator;
        this.tradeService = tradeService;
        this.portfolioService = portfolioService;
    }

    @PostConstruct
    public void init() {
        marketDataSimulator.getAllPrices().keySet().forEach(symbol -> {
            bidBooks.put(symbol, new TreeMap<>(Comparator.reverseOrder()));
            askBooks.put(symbol, new TreeMap<>());
            symbolLocks.put(symbol, new ReentrantLock());
        });
    }

    public List<Trade> submitOrder(Order order) {
        String symbol = order.getSymbol();
        ReentrantLock lock = symbolLocks.computeIfAbsent(symbol, k -> new ReentrantLock());
        lock.lock();
        try {
            // Initialize books if new symbol
            bidBooks.computeIfAbsent(symbol, k -> new TreeMap<>(Comparator.reverseOrder()));
            askBooks.computeIfAbsent(symbol, k -> new TreeMap<>());

            List<Trade> trades;
            if (order.getType() == OrderType.MARKET) {
                trades = matchMarketOrder(order);
            } else {
                trades = matchLimitOrder(order);
            }

            // If order still has remaining quantity after matching, add to book (limit only)
            if (order.getType() == OrderType.LIMIT && order.getRemainingQuantity().compareTo(BigDecimal.ZERO) > 0
                    && order.getStatus() != OrderStatus.CANCELLED) {
                addToBook(order);
            }

            // Update order status
            if (order.getFilledQuantity().compareTo(BigDecimal.ZERO) == 0) {
                if (order.getType() == OrderType.MARKET) {
                    order.setStatus(OrderStatus.REJECTED); // No liquidity for market order
                }
                // Limit order stays PENDING
            } else if (order.getRemainingQuantity().compareTo(BigDecimal.ZERO) == 0) {
                order.setStatus(OrderStatus.FILLED);
            } else {
                order.setStatus(OrderStatus.PARTIALLY_FILLED);
            }

            // Publish order book update
            publishOrderBook(symbol);

            return trades;
        } finally {
            lock.unlock();
        }
    }

    private List<Trade> matchMarketOrder(Order order) {
        TreeMap<BigDecimal, LinkedList<Order>> oppositeBook =
                order.getSide() == OrderSide.BUY ? askBooks.get(order.getSymbol()) : bidBooks.get(order.getSymbol());

        if (oppositeBook == null || oppositeBook.isEmpty()) {
            return Collections.emptyList();
        }

        return matchAgainstBook(order, oppositeBook);
    }

    private List<Trade> matchLimitOrder(Order order) {
        TreeMap<BigDecimal, LinkedList<Order>> oppositeBook =
                order.getSide() == OrderSide.BUY ? askBooks.get(order.getSymbol()) : bidBooks.get(order.getSymbol());

        if (oppositeBook == null || oppositeBook.isEmpty()) {
            return Collections.emptyList();
        }

        List<Trade> trades = new ArrayList<>();
        Iterator<Map.Entry<BigDecimal, LinkedList<Order>>> it = oppositeBook.entrySet().iterator();

        while (it.hasNext() && order.getRemainingQuantity().compareTo(BigDecimal.ZERO) > 0) {
            Map.Entry<BigDecimal, LinkedList<Order>> entry = it.next();
            BigDecimal priceLevel = entry.getKey();

            // Check if price is compatible
            if (order.getSide() == OrderSide.BUY && priceLevel.compareTo(order.getPrice()) > 0) {
                break; // Ask price too high for buy limit
            }
            if (order.getSide() == OrderSide.SELL && priceLevel.compareTo(order.getPrice()) < 0) {
                break; // Bid price too low for sell limit
            }

            LinkedList<Order> ordersAtLevel = entry.getValue();
            Iterator<Order> orderIt = ordersAtLevel.iterator();

            while (orderIt.hasNext() && order.getRemainingQuantity().compareTo(BigDecimal.ZERO) > 0) {
                Order restingOrder = orderIt.next();
                Trade trade = executeTrade(order, restingOrder, priceLevel);
                trades.add(trade);

                if (restingOrder.getRemainingQuantity().compareTo(BigDecimal.ZERO) == 0) {
                    restingOrder.setStatus(OrderStatus.FILLED);
                    orderIt.remove();
                } else {
                    restingOrder.setStatus(OrderStatus.PARTIALLY_FILLED);
                }

                tradeService.saveTrade(trade);
                tradeService.updateOrder(restingOrder);
            }

            if (ordersAtLevel.isEmpty()) {
                it.remove();
            }
        }

        return trades;
    }

    private List<Trade> matchAgainstBook(Order order, TreeMap<BigDecimal, LinkedList<Order>> oppositeBook) {
        List<Trade> trades = new ArrayList<>();
        Iterator<Map.Entry<BigDecimal, LinkedList<Order>>> it = oppositeBook.entrySet().iterator();

        while (it.hasNext() && order.getRemainingQuantity().compareTo(BigDecimal.ZERO) > 0) {
            Map.Entry<BigDecimal, LinkedList<Order>> entry = it.next();
            BigDecimal priceLevel = entry.getKey();
            LinkedList<Order> ordersAtLevel = entry.getValue();
            Iterator<Order> orderIt = ordersAtLevel.iterator();

            while (orderIt.hasNext() && order.getRemainingQuantity().compareTo(BigDecimal.ZERO) > 0) {
                Order restingOrder = orderIt.next();
                Trade trade = executeTrade(order, restingOrder, priceLevel);
                trades.add(trade);

                if (restingOrder.getRemainingQuantity().compareTo(BigDecimal.ZERO) == 0) {
                    restingOrder.setStatus(OrderStatus.FILLED);
                    orderIt.remove();
                } else {
                    restingOrder.setStatus(OrderStatus.PARTIALLY_FILLED);
                }

                tradeService.saveTrade(trade);
                tradeService.updateOrder(restingOrder);
            }

            if (ordersAtLevel.isEmpty()) {
                it.remove();
            }
        }

        return trades;
    }

    private Trade executeTrade(Order aggressorOrder, Order restingOrder, BigDecimal price) {
        BigDecimal tradeQty = aggressorOrder.getRemainingQuantity().min(restingOrder.getRemainingQuantity());

        // Update aggressor
        aggressorOrder.setFilledQuantity(aggressorOrder.getFilledQuantity().add(tradeQty));
        updateAvgFillPrice(aggressorOrder, price, tradeQty);

        // Update resting order
        restingOrder.setFilledQuantity(restingOrder.getFilledQuantity().add(tradeQty));
        updateAvgFillPrice(restingOrder, price, tradeQty);

        // Determine buy/sell order IDs
        UUID buyOrderId = aggressorOrder.getSide() == OrderSide.BUY ? aggressorOrder.getId() : restingOrder.getId();
        UUID sellOrderId = aggressorOrder.getSide() == OrderSide.SELL ? aggressorOrder.getId() : restingOrder.getId();

        Trade trade = new Trade();
        trade.setSymbol(aggressorOrder.getSymbol());
        trade.setBuyOrderId(buyOrderId);
        trade.setSellOrderId(sellOrderId);
        trade.setPrice(price);
        trade.setQuantity(tradeQty);
        trade.setTimestamp(Instant.now());

        // Update portfolio for both sides
        portfolioService.updatePosition(aggressorOrder.getSymbol(), aggressorOrder.getSide(), tradeQty, price);

        log.info("Trade executed: {} {} @ {} qty {}", aggressorOrder.getSymbol(),
                aggressorOrder.getSide(), price, tradeQty);

        return trade;
    }

    private void updateAvgFillPrice(Order order, BigDecimal fillPrice, BigDecimal fillQty) {
        BigDecimal totalCost = order.getAvgFillPrice().multiply(order.getFilledQuantity().subtract(fillQty))
                .add(fillPrice.multiply(fillQty));
        BigDecimal totalQty = order.getFilledQuantity();
        if (totalQty.compareTo(BigDecimal.ZERO) > 0) {
            order.setAvgFillPrice(totalCost.divide(totalQty, 8, RoundingMode.HALF_UP));
        }
    }

    private void addToBook(Order order) {
        TreeMap<BigDecimal, LinkedList<Order>> book =
                order.getSide() == OrderSide.BUY ? bidBooks.get(order.getSymbol()) : askBooks.get(order.getSymbol());

        BigDecimal price = order.getPrice();
        book.computeIfAbsent(price, k -> new LinkedList<>()).add(order);
    }

    public void publishOrderBook(String symbol) {
        OrderBookSnapshot snapshot = getOrderBookSnapshot(symbol);
        messagingTemplate.convertAndSend("/topic/orderbook/" + symbol, snapshot);
    }

    public OrderBookSnapshot getOrderBookSnapshot(String symbol) {
        TreeMap<BigDecimal, LinkedList<Order>> bids = bidBooks.getOrDefault(symbol, new TreeMap<>(Comparator.reverseOrder()));
        TreeMap<BigDecimal, LinkedList<Order>> asks = askBooks.getOrDefault(symbol, new TreeMap<>());

        List<OrderBookLevel> bidLevels = bids.entrySet().stream()
                .limit(20)
                .map(e -> new OrderBookLevel(
                        e.getKey(),
                        e.getValue().stream().map(Order::getRemainingQuantity).reduce(BigDecimal.ZERO, BigDecimal::add),
                        e.getValue().size()
                ))
                .collect(Collectors.toList());

        List<OrderBookLevel> askLevels = asks.entrySet().stream()
                .limit(20)
                .map(e -> new OrderBookLevel(
                        e.getKey(),
                        e.getValue().stream().map(Order::getRemainingQuantity).reduce(BigDecimal.ZERO, BigDecimal::add),
                        e.getValue().size()
                ))
                .collect(Collectors.toList());

        return new OrderBookSnapshot(symbol, bidLevels, askLevels);
    }
}
