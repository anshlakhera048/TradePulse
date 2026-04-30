package com.tradepulse.repository;

import com.tradepulse.model.Order;
import com.tradepulse.model.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface OrderRepository extends JpaRepository<Order, UUID> {
    List<Order> findBySymbolOrderByTimestampDesc(String symbol);
    List<Order> findAllByOrderByTimestampDesc();
    List<Order> findByStatus(OrderStatus status);
    List<Order> findBySymbolAndStatus(String symbol, OrderStatus status);
}
