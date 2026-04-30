package com.tradepulse.service;

import com.tradepulse.model.Order;
import com.tradepulse.model.Trade;
import com.tradepulse.repository.OrderRepository;
import com.tradepulse.repository.TradeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class TradeService {

    private final TradeRepository tradeRepository;
    private final OrderRepository orderRepository;

    public TradeService(TradeRepository tradeRepository, OrderRepository orderRepository) {
        this.tradeRepository = tradeRepository;
        this.orderRepository = orderRepository;
    }

    @Transactional
    public Trade saveTrade(Trade trade) {
        return tradeRepository.save(trade);
    }

    @Transactional
    public Order updateOrder(Order order) {
        return orderRepository.save(order);
    }

    public List<Trade> getTradesBySymbol(String symbol) {
        return tradeRepository.findBySymbolOrderByTimestampDesc(symbol);
    }

    public List<Trade> getRecentTrades(String symbol, int limit) {
        return tradeRepository.findBySymbolOrderByTimestampDesc(symbol).stream()
                .limit(limit)
                .toList();
    }

    public List<Trade> getAllTrades() {
        return tradeRepository.findAllByOrderByTimestampDesc();
    }
}
