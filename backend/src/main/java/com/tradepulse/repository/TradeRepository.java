package com.tradepulse.repository;

import com.tradepulse.model.Trade;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface TradeRepository extends JpaRepository<Trade, UUID> {
    List<Trade> findBySymbolOrderByTimestampDesc(String symbol);
    List<Trade> findAllByOrderByTimestampDesc();
}
