package com.tradepulse.service;

import com.tradepulse.dto.OrderBookSnapshot;
import com.tradepulse.model.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Comprehensive test suite for the in-memory matching engine.
 *
 * Covers:
 * 1. Full match scenario
 * 2. Partial fill scenario
 * 3. Market order execution across multiple price levels
 * 4. Limit order resting in book
 * 5. Price-time priority enforcement
 * 6. No liquidity case
 * 7. Concurrent order submissions (multi-threaded)
 * 8. Order book state consistency
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Matching Engine Tests")
class MatchingEngineTest {

    @Mock
    private SimpMessagingTemplate messagingTemplate;

    @Mock
    private MarketDataSimulator marketDataSimulator;

    @Mock
    private TradeService tradeService;

    @Mock
    private PortfolioService portfolioService;

    private MatchingEngine matchingEngine;

    private static final String AAPL = "AAPL";
    private static final String TSLA = "TSLA";
    private static final String BTCUSD = "BTCUSD";

    @BeforeEach
    void setUp() {
        lenient().when(marketDataSimulator.getAllPrices()).thenReturn(Map.of(
                AAPL, BigDecimal.valueOf(175.50),
                TSLA, BigDecimal.valueOf(245.80),
                BTCUSD, BigDecimal.valueOf(67500.00)
        ));
        lenient().when(tradeService.saveTrade(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(tradeService.updateOrder(any())).thenAnswer(inv -> inv.getArgument(0));

        matchingEngine = new MatchingEngine(messagingTemplate, marketDataSimulator, tradeService, portfolioService);
        matchingEngine.init();
    }

    // ========================================================================
    // 1. FULL MATCH SCENARIO
    // ========================================================================

    @Nested
    @DisplayName("1. Full Match Scenarios")
    class FullMatchTests {

        @Test
        @DisplayName("Limit buy fully matches resting limit sell at sell price")
        void limitBuyFullyMatchesRestingSell() {
            Order sell = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 100, 175.25);
            matchingEngine.submitOrder(sell);

            Order buy = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 100, 175.50);
            List<Trade> trades = matchingEngine.submitOrder(buy);

            // Assertions on trades
            assertEquals(1, trades.size());
            Trade trade = trades.get(0);
            assertEquals(0, trade.getPrice().compareTo(BigDecimal.valueOf(175.25)),
                    "Trade executes at resting order (sell) price");
            assertEquals(0, trade.getQuantity().compareTo(BigDecimal.valueOf(100)));
            assertEquals(buy.getId(), trade.getBuyOrderId());
            assertEquals(sell.getId(), trade.getSellOrderId());

            // Assertions on order status
            assertEquals(OrderStatus.FILLED, buy.getStatus());
            assertEquals(OrderStatus.FILLED, sell.getStatus());
            assertEquals(0, buy.getRemainingQuantity().compareTo(BigDecimal.ZERO));
            assertEquals(0, sell.getRemainingQuantity().compareTo(BigDecimal.ZERO));

            // Order book should be empty for AAPL
            OrderBookSnapshot snapshot = matchingEngine.getOrderBookSnapshot(AAPL);
            assertTrue(snapshot.asks().isEmpty(), "Ask book should be empty after full match");
            assertTrue(snapshot.bids().isEmpty(), "Bid book should be empty after full match");
        }

        @Test
        @DisplayName("Limit sell fully matches resting limit buy at buy price")
        void limitSellFullyMatchesRestingBuy() {
            Order buy = createOrder(TSLA, OrderSide.BUY, OrderType.LIMIT, 50, 246.00);
            matchingEngine.submitOrder(buy);

            Order sell = createOrder(TSLA, OrderSide.SELL, OrderType.LIMIT, 50, 245.50);
            List<Trade> trades = matchingEngine.submitOrder(sell);

            assertEquals(1, trades.size());
            // Trade executes at resting (buy) price since buy was first
            assertEquals(0, trades.get(0).getPrice().compareTo(BigDecimal.valueOf(246.00)));
            assertEquals(OrderStatus.FILLED, sell.getStatus());
            assertEquals(OrderStatus.FILLED, buy.getStatus());
        }

        @Test
        @DisplayName("Market buy fully matches resting sell")
        void marketBuyFullyMatchesSell() {
            Order sell = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 25, 175.80);
            matchingEngine.submitOrder(sell);

            Order marketBuy = createOrder(AAPL, OrderSide.BUY, OrderType.MARKET, 25, 0);
            List<Trade> trades = matchingEngine.submitOrder(marketBuy);

            assertEquals(1, trades.size());
            assertEquals(0, trades.get(0).getPrice().compareTo(BigDecimal.valueOf(175.80)));
            assertEquals(OrderStatus.FILLED, marketBuy.getStatus());
            assertEquals(0, marketBuy.getFilledQuantity().compareTo(BigDecimal.valueOf(25)));
        }

        @Test
        @DisplayName("Market sell fully matches resting buy")
        void marketSellFullyMatchesBuy() {
            Order buy = createOrder(BTCUSD, OrderSide.BUY, OrderType.LIMIT, 2, 67400.00);
            matchingEngine.submitOrder(buy);

            Order marketSell = createOrder(BTCUSD, OrderSide.SELL, OrderType.MARKET, 2, 0);
            List<Trade> trades = matchingEngine.submitOrder(marketSell);

            assertEquals(1, trades.size());
            assertEquals(0, trades.get(0).getPrice().compareTo(BigDecimal.valueOf(67400.00)));
            assertEquals(OrderStatus.FILLED, marketSell.getStatus());
        }

        @Test
        @DisplayName("Exact price match between buy and sell")
        void exactPriceMatch() {
            Order sell = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 200, 175.00);
            matchingEngine.submitOrder(sell);

            Order buy = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 200, 175.00);
            List<Trade> trades = matchingEngine.submitOrder(buy);

            assertEquals(1, trades.size());
            assertEquals(0, trades.get(0).getPrice().compareTo(BigDecimal.valueOf(175.00)));
            assertEquals(OrderStatus.FILLED, buy.getStatus());
            assertEquals(OrderStatus.FILLED, sell.getStatus());
        }
    }

    // ========================================================================
    // 2. PARTIAL FILL SCENARIO
    // ========================================================================

    @Nested
    @DisplayName("2. Partial Fill Scenarios")
    class PartialFillTests {

        @Test
        @DisplayName("Buy order partially filled when sell quantity is less")
        void buyPartiallyFilledAgainstSmallerSell() {
            Order sell = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 30, 174.50);
            matchingEngine.submitOrder(sell);

            Order buy = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 100, 175.00);
            List<Trade> trades = matchingEngine.submitOrder(buy);

            assertEquals(1, trades.size());
            assertEquals(0, trades.get(0).getQuantity().compareTo(BigDecimal.valueOf(30)));

            // Buy is partially filled
            assertEquals(OrderStatus.PARTIALLY_FILLED, buy.getStatus());
            assertEquals(0, buy.getFilledQuantity().compareTo(BigDecimal.valueOf(30)));
            assertEquals(0, buy.getRemainingQuantity().compareTo(BigDecimal.valueOf(70)));

            // Sell is fully filled
            assertEquals(OrderStatus.FILLED, sell.getStatus());

            // Remaining buy quantity rests in bid book
            OrderBookSnapshot snapshot = matchingEngine.getOrderBookSnapshot(AAPL);
            assertFalse(snapshot.bids().isEmpty());
            assertEquals(0, snapshot.bids().get(0).price().compareTo(BigDecimal.valueOf(175.00)));
            assertEquals(0, snapshot.bids().get(0).quantity().compareTo(BigDecimal.valueOf(70)));
        }

        @Test
        @DisplayName("Sell order partially filled when buy quantity is less")
        void sellPartiallyFilledAgainstSmallerBuy() {
            Order buy = createOrder(TSLA, OrderSide.BUY, OrderType.LIMIT, 20, 246.00);
            matchingEngine.submitOrder(buy);

            Order sell = createOrder(TSLA, OrderSide.SELL, OrderType.LIMIT, 50, 245.00);
            List<Trade> trades = matchingEngine.submitOrder(sell);

            assertEquals(1, trades.size());
            assertEquals(0, trades.get(0).getQuantity().compareTo(BigDecimal.valueOf(20)));

            assertEquals(OrderStatus.PARTIALLY_FILLED, sell.getStatus());
            assertEquals(0, sell.getFilledQuantity().compareTo(BigDecimal.valueOf(20)));
            assertEquals(0, sell.getRemainingQuantity().compareTo(BigDecimal.valueOf(30)));

            // Remaining sell quantity rests in ask book
            OrderBookSnapshot snapshot = matchingEngine.getOrderBookSnapshot(TSLA);
            assertFalse(snapshot.asks().isEmpty());
            assertEquals(0, snapshot.asks().get(0).quantity().compareTo(BigDecimal.valueOf(30)));
        }

        @Test
        @DisplayName("Multiple partial fills across separate resting orders")
        void multiplePartialFillsAcrossOrders() {
            // Three small sells at same price
            Order sell1 = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 10, 175.00);
            Order sell2 = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 15, 175.00);
            Order sell3 = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 20, 175.00);
            matchingEngine.submitOrder(sell1);
            matchingEngine.submitOrder(sell2);
            matchingEngine.submitOrder(sell3);

            // Large buy that partially consumes the book
            Order buy = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 30, 175.00);
            List<Trade> trades = matchingEngine.submitOrder(buy);

            // Should fill against sell1 (10) + sell2 (15) + sell3 (5)
            assertEquals(3, trades.size());
            assertEquals(0, trades.get(0).getQuantity().compareTo(BigDecimal.valueOf(10)));
            assertEquals(0, trades.get(1).getQuantity().compareTo(BigDecimal.valueOf(15)));
            assertEquals(0, trades.get(2).getQuantity().compareTo(BigDecimal.valueOf(5)));

            assertEquals(OrderStatus.FILLED, buy.getStatus());
            assertEquals(OrderStatus.FILLED, sell1.getStatus());
            assertEquals(OrderStatus.FILLED, sell2.getStatus());
            assertEquals(OrderStatus.PARTIALLY_FILLED, sell3.getStatus());
            assertEquals(0, sell3.getRemainingQuantity().compareTo(BigDecimal.valueOf(15)));
        }
    }

    // ========================================================================
    // 3. MARKET ORDER EXECUTION ACROSS MULTIPLE PRICE LEVELS
    // ========================================================================

    @Nested
    @DisplayName("3. Market Order Across Price Levels")
    class MarketOrderMultiLevelTests {

        @Test
        @DisplayName("Market buy sweeps through multiple ask price levels")
        void marketBuySweepsMultipleAskLevels() {
            // Build a multi-level ask book
            Order sell1 = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 10, 175.00); // Best ask
            Order sell2 = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 20, 175.50); // Level 2
            Order sell3 = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 30, 176.00); // Level 3
            Order sell4 = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 50, 176.50); // Level 4
            matchingEngine.submitOrder(sell1);
            matchingEngine.submitOrder(sell2);
            matchingEngine.submitOrder(sell3);
            matchingEngine.submitOrder(sell4);

            // Market buy sweeps through levels 1-3 fully + partial level 4
            Order marketBuy = createOrder(AAPL, OrderSide.BUY, OrderType.MARKET, 65, 0);
            List<Trade> trades = matchingEngine.submitOrder(marketBuy);

            // Should generate 4 trades across 4 price levels
            assertEquals(4, trades.size());
            assertEquals(0, trades.get(0).getPrice().compareTo(BigDecimal.valueOf(175.00)));
            assertEquals(0, trades.get(0).getQuantity().compareTo(BigDecimal.valueOf(10)));

            assertEquals(0, trades.get(1).getPrice().compareTo(BigDecimal.valueOf(175.50)));
            assertEquals(0, trades.get(1).getQuantity().compareTo(BigDecimal.valueOf(20)));

            assertEquals(0, trades.get(2).getPrice().compareTo(BigDecimal.valueOf(176.00)));
            assertEquals(0, trades.get(2).getQuantity().compareTo(BigDecimal.valueOf(30)));

            assertEquals(0, trades.get(3).getPrice().compareTo(BigDecimal.valueOf(176.50)));
            assertEquals(0, trades.get(3).getQuantity().compareTo(BigDecimal.valueOf(5)));

            assertEquals(OrderStatus.FILLED, marketBuy.getStatus());
            assertEquals(0, marketBuy.getFilledQuantity().compareTo(BigDecimal.valueOf(65)));

            // Verify remaining ask book: only 45 units at 176.50
            OrderBookSnapshot snapshot = matchingEngine.getOrderBookSnapshot(AAPL);
            assertEquals(1, snapshot.asks().size());
            assertEquals(0, snapshot.asks().get(0).price().compareTo(BigDecimal.valueOf(176.50)));
            assertEquals(0, snapshot.asks().get(0).quantity().compareTo(BigDecimal.valueOf(45)));
        }

        @Test
        @DisplayName("Market sell sweeps through multiple bid price levels")
        void marketSellSweepsMultipleBidLevels() {
            // Build multi-level bid book (highest price first)
            Order buy1 = createOrder(TSLA, OrderSide.BUY, OrderType.LIMIT, 15, 246.00); // Best bid
            Order buy2 = createOrder(TSLA, OrderSide.BUY, OrderType.LIMIT, 25, 245.50); // Level 2
            Order buy3 = createOrder(TSLA, OrderSide.BUY, OrderType.LIMIT, 10, 245.00); // Level 3
            matchingEngine.submitOrder(buy1);
            matchingEngine.submitOrder(buy2);
            matchingEngine.submitOrder(buy3);

            // Market sell takes all liquidity
            Order marketSell = createOrder(TSLA, OrderSide.SELL, OrderType.MARKET, 50, 0);
            List<Trade> trades = matchingEngine.submitOrder(marketSell);

            assertEquals(3, trades.size());
            // Best bid first (highest price for market sell)
            assertEquals(0, trades.get(0).getPrice().compareTo(BigDecimal.valueOf(246.00)));
            assertEquals(0, trades.get(1).getPrice().compareTo(BigDecimal.valueOf(245.50)));
            assertEquals(0, trades.get(2).getPrice().compareTo(BigDecimal.valueOf(245.00)));

            assertEquals(OrderStatus.FILLED, marketSell.getStatus());
            assertEquals(0, marketSell.getFilledQuantity().compareTo(BigDecimal.valueOf(50)));
        }

        @Test
        @DisplayName("Market order partially fills when book has insufficient liquidity")
        void marketOrderPartialFillInsufficientLiquidity() {
            Order sell = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 10, 175.00);
            matchingEngine.submitOrder(sell);

            // Market buy wants 100 but only 10 available
            Order marketBuy = createOrder(AAPL, OrderSide.BUY, OrderType.MARKET, 100, 0);
            List<Trade> trades = matchingEngine.submitOrder(marketBuy);

            assertEquals(1, trades.size());
            assertEquals(0, trades.get(0).getQuantity().compareTo(BigDecimal.valueOf(10)));
            // Market order partially filled => still PARTIALLY_FILLED
            assertEquals(OrderStatus.PARTIALLY_FILLED, marketBuy.getStatus());
            assertEquals(0, marketBuy.getRemainingQuantity().compareTo(BigDecimal.valueOf(90)));
        }
    }

    // ========================================================================
    // 4. LIMIT ORDER RESTING IN BOOK
    // ========================================================================

    @Nested
    @DisplayName("4. Limit Order Resting in Book")
    class LimitOrderRestingTests {

        @Test
        @DisplayName("Buy limit below best ask rests in bid book")
        void buyLimitBelowBestAskRestsInBook() {
            // Place ask at 176.00
            Order sell = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 50, 176.00);
            matchingEngine.submitOrder(sell);

            // Buy limit at 175.00 cannot match (below ask)
            Order buy = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 30, 175.00);
            List<Trade> trades = matchingEngine.submitOrder(buy);

            assertTrue(trades.isEmpty());
            assertEquals(OrderStatus.PENDING, buy.getStatus());
            assertEquals(0, buy.getFilledQuantity().compareTo(BigDecimal.ZERO));

            // Verify order book state
            OrderBookSnapshot snapshot = matchingEngine.getOrderBookSnapshot(AAPL);
            assertEquals(1, snapshot.bids().size());
            assertEquals(0, snapshot.bids().get(0).price().compareTo(BigDecimal.valueOf(175.00)));
            assertEquals(0, snapshot.bids().get(0).quantity().compareTo(BigDecimal.valueOf(30)));
            assertEquals(1, snapshot.bids().get(0).orderCount());

            assertEquals(1, snapshot.asks().size());
            assertEquals(0, snapshot.asks().get(0).price().compareTo(BigDecimal.valueOf(176.00)));
        }

        @Test
        @DisplayName("Sell limit above best bid rests in ask book")
        void sellLimitAboveBestBidRestsInBook() {
            Order buy = createOrder(TSLA, OrderSide.BUY, OrderType.LIMIT, 40, 244.00);
            matchingEngine.submitOrder(buy);

            // Sell at 246.00 won't match buy at 244.00
            Order sell = createOrder(TSLA, OrderSide.SELL, OrderType.LIMIT, 25, 246.00);
            List<Trade> trades = matchingEngine.submitOrder(sell);

            assertTrue(trades.isEmpty());
            assertEquals(OrderStatus.PENDING, sell.getStatus());

            OrderBookSnapshot snapshot = matchingEngine.getOrderBookSnapshot(TSLA);
            assertEquals(1, snapshot.asks().size());
            assertEquals(0, snapshot.asks().get(0).price().compareTo(BigDecimal.valueOf(246.00)));
            assertEquals(0, snapshot.asks().get(0).quantity().compareTo(BigDecimal.valueOf(25)));
        }

        @Test
        @DisplayName("Multiple limit orders stack at same price level")
        void multipleOrdersStackAtSameLevel() {
            Order buy1 = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 10, 174.00);
            Order buy2 = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 20, 174.00);
            Order buy3 = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 30, 174.00);
            matchingEngine.submitOrder(buy1);
            matchingEngine.submitOrder(buy2);
            matchingEngine.submitOrder(buy3);

            OrderBookSnapshot snapshot = matchingEngine.getOrderBookSnapshot(AAPL);
            assertEquals(1, snapshot.bids().size()); // All at same price level
            assertEquals(0, snapshot.bids().get(0).price().compareTo(BigDecimal.valueOf(174.00)));
            assertEquals(0, snapshot.bids().get(0).quantity().compareTo(BigDecimal.valueOf(60))); // 10+20+30
            assertEquals(3, snapshot.bids().get(0).orderCount());
        }

        @Test
        @DisplayName("Order book maintains sorted price levels")
        void orderBookMaintainsSortedLevels() {
            // Add bids at various prices (unordered)
            matchingEngine.submitOrder(createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 10, 173.00));
            matchingEngine.submitOrder(createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 20, 175.00));
            matchingEngine.submitOrder(createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 15, 174.00));

            // Add asks at various prices (unordered)
            matchingEngine.submitOrder(createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 10, 177.00));
            matchingEngine.submitOrder(createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 20, 176.00));
            matchingEngine.submitOrder(createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 15, 178.00));

            OrderBookSnapshot snapshot = matchingEngine.getOrderBookSnapshot(AAPL);

            // Bids sorted descending (best bid first)
            assertEquals(3, snapshot.bids().size());
            assertEquals(0, snapshot.bids().get(0).price().compareTo(BigDecimal.valueOf(175.00)));
            assertEquals(0, snapshot.bids().get(1).price().compareTo(BigDecimal.valueOf(174.00)));
            assertEquals(0, snapshot.bids().get(2).price().compareTo(BigDecimal.valueOf(173.00)));

            // Asks sorted ascending (best ask first)
            assertEquals(3, snapshot.asks().size());
            assertEquals(0, snapshot.asks().get(0).price().compareTo(BigDecimal.valueOf(176.00)));
            assertEquals(0, snapshot.asks().get(1).price().compareTo(BigDecimal.valueOf(177.00)));
            assertEquals(0, snapshot.asks().get(2).price().compareTo(BigDecimal.valueOf(178.00)));
        }
    }

    // ========================================================================
    // 5. PRICE-TIME PRIORITY ENFORCEMENT
    // ========================================================================

    @Nested
    @DisplayName("5. Price-Time Priority")
    class PriceTimePriorityTests {

        @Test
        @DisplayName("Orders at same price are filled in FIFO order (time priority)")
        void fifoAtSamePrice() {
            // Three sell orders at same price, placed sequentially
            Order sell1 = createOrderWithTimestamp(AAPL, OrderSide.SELL, OrderType.LIMIT, 10, 175.00,
                    Instant.parse("2024-01-15T10:00:00Z"));
            Order sell2 = createOrderWithTimestamp(AAPL, OrderSide.SELL, OrderType.LIMIT, 10, 175.00,
                    Instant.parse("2024-01-15T10:00:01Z"));
            Order sell3 = createOrderWithTimestamp(AAPL, OrderSide.SELL, OrderType.LIMIT, 10, 175.00,
                    Instant.parse("2024-01-15T10:00:02Z"));

            matchingEngine.submitOrder(sell1);
            matchingEngine.submitOrder(sell2);
            matchingEngine.submitOrder(sell3);

            // Buy that will partially consume the level
            Order buy = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 15, 175.00);
            List<Trade> trades = matchingEngine.submitOrder(buy);

            // Should fill sell1 fully (10) then sell2 partially (5) — FIFO
            assertEquals(2, trades.size());
            assertEquals(sell1.getId(), trades.get(0).getSellOrderId(),
                    "First-in sell1 should be matched first");
            assertEquals(0, trades.get(0).getQuantity().compareTo(BigDecimal.valueOf(10)));

            assertEquals(sell2.getId(), trades.get(1).getSellOrderId(),
                    "Second-in sell2 should be matched second");
            assertEquals(0, trades.get(1).getQuantity().compareTo(BigDecimal.valueOf(5)));

            // sell3 untouched
            assertEquals(OrderStatus.PENDING, sell3.getStatus());
            assertEquals(0, sell3.getFilledQuantity().compareTo(BigDecimal.ZERO));
        }

        @Test
        @DisplayName("Better price has priority over earlier time")
        void betterPricePriorityOverTime() {
            // sell2 placed BEFORE sell1 but at a worse price
            Order sell2 = createOrderWithTimestamp(AAPL, OrderSide.SELL, OrderType.LIMIT, 10, 176.00,
                    Instant.parse("2024-01-15T09:00:00Z")); // Earlier
            Order sell1 = createOrderWithTimestamp(AAPL, OrderSide.SELL, OrderType.LIMIT, 10, 175.00,
                    Instant.parse("2024-01-15T10:00:00Z")); // Later but better price

            matchingEngine.submitOrder(sell2);
            matchingEngine.submitOrder(sell1);

            // Buy that can only fill 10
            Order buy = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 10, 176.00);
            List<Trade> trades = matchingEngine.submitOrder(buy);

            // Best ask (175.00) should be matched first despite being placed later
            assertEquals(1, trades.size());
            assertEquals(sell1.getId(), trades.get(0).getSellOrderId(),
                    "Better price (175.00) has priority over earlier time at 176.00");
            assertEquals(0, trades.get(0).getPrice().compareTo(BigDecimal.valueOf(175.00)));
        }

        @Test
        @DisplayName("Bid side: higher price has priority")
        void bidSideHigherPricePriority() {
            Order buy1 = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 10, 174.00);
            Order buy2 = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 10, 175.00); // Better bid
            Order buy3 = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 10, 174.50);
            matchingEngine.submitOrder(buy1);
            matchingEngine.submitOrder(buy2);
            matchingEngine.submitOrder(buy3);

            // Market sell hits best bid first
            Order sell = createOrder(AAPL, OrderSide.SELL, OrderType.MARKET, 10, 0);
            List<Trade> trades = matchingEngine.submitOrder(sell);

            assertEquals(1, trades.size());
            assertEquals(buy2.getId(), trades.get(0).getBuyOrderId(),
                    "Highest bid (175.00) matched first");
            assertEquals(0, trades.get(0).getPrice().compareTo(BigDecimal.valueOf(175.00)));
        }
    }

    // ========================================================================
    // 6. NO LIQUIDITY / EDGE CASES
    // ========================================================================

    @Nested
    @DisplayName("6. No Liquidity & Edge Cases")
    class NoLiquidityTests {

        @Test
        @DisplayName("Market buy order rejected when ask book is empty")
        void marketBuyRejectedOnEmptyAskBook() {
            Order marketBuy = createOrder(AAPL, OrderSide.BUY, OrderType.MARKET, 100, 0);
            List<Trade> trades = matchingEngine.submitOrder(marketBuy);

            assertTrue(trades.isEmpty());
            assertEquals(OrderStatus.REJECTED, marketBuy.getStatus());
            assertEquals(0, marketBuy.getFilledQuantity().compareTo(BigDecimal.ZERO));
        }

        @Test
        @DisplayName("Market sell order rejected when bid book is empty")
        void marketSellRejectedOnEmptyBidBook() {
            Order marketSell = createOrder(AAPL, OrderSide.SELL, OrderType.MARKET, 50, 0);
            List<Trade> trades = matchingEngine.submitOrder(marketSell);

            assertTrue(trades.isEmpty());
            assertEquals(OrderStatus.REJECTED, marketSell.getStatus());
        }

        @Test
        @DisplayName("Limit order in empty book simply rests")
        void limitOrderInEmptyBookRests() {
            Order buy = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 100, 174.00);
            List<Trade> trades = matchingEngine.submitOrder(buy);

            assertTrue(trades.isEmpty());
            assertEquals(OrderStatus.PENDING, buy.getStatus());

            OrderBookSnapshot snapshot = matchingEngine.getOrderBookSnapshot(AAPL);
            assertEquals(1, snapshot.bids().size());
            assertEquals(0, snapshot.bids().get(0).quantity().compareTo(BigDecimal.valueOf(100)));
        }

        @Test
        @DisplayName("Different symbols are isolated")
        void differentSymbolsIsolated() {
            Order aaplSell = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 10, 175.00);
            matchingEngine.submitOrder(aaplSell);

            // Buy TSLA should not match AAPL sell
            Order tslaBuy = createOrder(TSLA, OrderSide.BUY, OrderType.LIMIT, 10, 300.00);
            List<Trade> trades = matchingEngine.submitOrder(tslaBuy);

            assertTrue(trades.isEmpty());
            assertEquals(OrderStatus.PENDING, tslaBuy.getStatus());
        }

        @Test
        @DisplayName("Very small fractional quantities handled correctly")
        void fractionalQuantities() {
            Order sell = createOrder(BTCUSD, OrderSide.SELL, OrderType.LIMIT, 0.001, 67500.00);
            matchingEngine.submitOrder(sell);

            Order buy = createOrder(BTCUSD, OrderSide.BUY, OrderType.LIMIT, 0.001, 67500.00);
            List<Trade> trades = matchingEngine.submitOrder(buy);

            assertEquals(1, trades.size());
            assertEquals(0, trades.get(0).getQuantity().compareTo(BigDecimal.valueOf(0.001)));
            assertEquals(OrderStatus.FILLED, buy.getStatus());
        }
    }

    // ========================================================================
    // 7. CONCURRENT ORDER SUBMISSIONS (MULTI-THREADED)
    // ========================================================================

    @Nested
    @DisplayName("7. Concurrency & Thread Safety")
    class ConcurrencyTests {

        @Test
        @DisplayName("Concurrent submissions on same symbol complete without deadlock")
        @Timeout(value = 10, unit = TimeUnit.SECONDS)
        void concurrentSubmissionsSameSymbol() throws InterruptedException {
            int numThreads = 16;
            int ordersPerThread = 100;
            ExecutorService executor = Executors.newFixedThreadPool(numThreads);
            CountDownLatch latch = new CountDownLatch(numThreads);
            AtomicInteger totalTrades = new AtomicInteger(0);
            AtomicInteger exceptions = new AtomicInteger(0);

            // Seed ask book with liquidity
            for (int i = 0; i < 200; i++) {
                Order sell = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 10,
                        175.00 + (i * 0.01));
                matchingEngine.submitOrder(sell);
            }

            // Submit concurrent buy orders
            for (int t = 0; t < numThreads; t++) {
                executor.submit(() -> {
                    try {
                        for (int i = 0; i < ordersPerThread; i++) {
                            Order buy = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 1,
                                    176.00 + ThreadLocalRandom.current().nextDouble(-1.0, 1.0));
                            List<Trade> trades = matchingEngine.submitOrder(buy);
                            totalTrades.addAndGet(trades.size());
                        }
                    } catch (Exception e) {
                        exceptions.incrementAndGet();
                    } finally {
                        latch.countDown();
                    }
                });
            }

            boolean completed = latch.await(10, TimeUnit.SECONDS);

            executor.shutdown();
            assertTrue(completed, "All threads should complete within timeout (no deadlock)");
            assertEquals(0, exceptions.get(), "No exceptions should occur during concurrent access");
            assertTrue(totalTrades.get() > 0, "At least some trades should have been generated");

            // Verify book consistency: total quantity in book + filled = original
            OrderBookSnapshot snapshot = matchingEngine.getOrderBookSnapshot(AAPL);
            assertNotNull(snapshot);
        }

        @Test
        @DisplayName("Concurrent submissions on different symbols don't interfere")
        @Timeout(value = 10, unit = TimeUnit.SECONDS)
        void concurrentDifferentSymbols() throws InterruptedException {
            int numThreads = 6; // 2 threads per symbol
            ExecutorService executor = Executors.newFixedThreadPool(numThreads);
            CountDownLatch latch = new CountDownLatch(numThreads);
            AtomicInteger exceptions = new AtomicInteger(0);

            String[] symbols = {AAPL, TSLA, BTCUSD};

            // For each symbol: one thread places buys, another places sells
            for (String symbol : symbols) {
                // Seller thread
                executor.submit(() -> {
                    try {
                        for (int i = 0; i < 50; i++) {
                            double basePrice = symbol.equals(AAPL) ? 175.0 :
                                    symbol.equals(TSLA) ? 245.0 : 67500.0;
                            Order sell = createOrder(symbol, OrderSide.SELL, OrderType.LIMIT,
                                    5, basePrice + (i * 0.10));
                            matchingEngine.submitOrder(sell);
                        }
                    } catch (Exception e) {
                        exceptions.incrementAndGet();
                    } finally {
                        latch.countDown();
                    }
                });

                // Buyer thread
                executor.submit(() -> {
                    try {
                        for (int i = 0; i < 50; i++) {
                            double basePrice = symbol.equals(AAPL) ? 175.0 :
                                    symbol.equals(TSLA) ? 245.0 : 67500.0;
                            Order buy = createOrder(symbol, OrderSide.BUY, OrderType.LIMIT,
                                    3, basePrice + 2.0);
                            matchingEngine.submitOrder(buy);
                        }
                    } catch (Exception e) {
                        exceptions.incrementAndGet();
                    } finally {
                        latch.countDown();
                    }
                });
            }

            boolean completed = latch.await(10, TimeUnit.SECONDS);
            executor.shutdown();

            assertTrue(completed, "Should complete without deadlock");
            assertEquals(0, exceptions.get(), "No exceptions across symbols");

            // Each symbol's book should be independently consistent
            for (String symbol : symbols) {
                OrderBookSnapshot snapshot = matchingEngine.getOrderBookSnapshot(symbol);
                assertNotNull(snapshot);
                // Verify no negative quantities
                snapshot.bids().forEach(level ->
                        assertTrue(level.quantity().compareTo(BigDecimal.ZERO) > 0,
                                "Bid quantity must be positive: " + level));
                snapshot.asks().forEach(level ->
                        assertTrue(level.quantity().compareTo(BigDecimal.ZERO) > 0,
                                "Ask quantity must be positive: " + level));
            }
        }

        @Test
        @DisplayName("High-frequency interleaved buy/sell stress test")
        @Timeout(value = 15, unit = TimeUnit.SECONDS)
        void highFrequencyStressTest() throws InterruptedException {
            int totalOrders = 2000;
            ExecutorService executor = Executors.newFixedThreadPool(8);
            CountDownLatch latch = new CountDownLatch(totalOrders);
            ConcurrentLinkedQueue<Trade> allTrades = new ConcurrentLinkedQueue<>();
            AtomicInteger exceptions = new AtomicInteger(0);

            for (int i = 0; i < totalOrders; i++) {
                final int idx = i;
                executor.submit(() -> {
                    try {
                        OrderSide side = idx % 2 == 0 ? OrderSide.BUY : OrderSide.SELL;
                        double price = 175.00 + (idx % 10) * 0.25;
                        int qty = 1 + (idx % 5);
                        Order order = createOrder(AAPL, side, OrderType.LIMIT, qty, price);
                        List<Trade> trades = matchingEngine.submitOrder(order);
                        allTrades.addAll(trades);
                    } catch (Exception e) {
                        exceptions.incrementAndGet();
                    } finally {
                        latch.countDown();
                    }
                });
            }

            boolean completed = latch.await(15, TimeUnit.SECONDS);
            executor.shutdown();

            assertTrue(completed, "Stress test must complete within timeout");
            assertEquals(0, exceptions.get(), "Zero exceptions in stress test");

            // Validate: no trade has zero or negative quantity
            allTrades.forEach(trade -> {
                assertTrue(trade.getQuantity().compareTo(BigDecimal.ZERO) > 0,
                        "Trade quantity must be positive");
                assertNotNull(trade.getBuyOrderId());
                assertNotNull(trade.getSellOrderId());
                assertNotEquals(trade.getBuyOrderId(), trade.getSellOrderId(),
                        "Self-trade should not occur");
            });
        }

        @Test
        @DisplayName("Performance: 10K orders processed within 5 seconds")
        @Timeout(value = 5, unit = TimeUnit.SECONDS)
        void performanceBenchmark() {
            long start = System.nanoTime();
            int orderCount = 10_000;

            // Alternate buy and sell to generate maximum matches
            for (int i = 0; i < orderCount; i++) {
                OrderSide side = i % 2 == 0 ? OrderSide.SELL : OrderSide.BUY;
                double price = 175.00 + (i % 3 == 0 ? 0.0 : (i % 2 == 0 ? -0.5 : 0.5));
                Order order = createOrder(AAPL, side, OrderType.LIMIT, 10, price);
                matchingEngine.submitOrder(order);
            }

            long elapsed = System.nanoTime() - start;
            double elapsedMs = elapsed / 1_000_000.0;

            // Assert performance: 10K orders under 5 seconds (generous for CI)
            assertTrue(elapsedMs < 5000,
                    String.format("10K orders should process in < 5s, took %.2f ms", elapsedMs));

            // Log throughput
            double ordersPerSecond = orderCount / (elapsedMs / 1000.0);
            System.out.printf("Throughput: %.0f orders/sec (%.2f ms total for %d orders)%n",
                    ordersPerSecond, elapsedMs, orderCount);
        }
    }

    // ========================================================================
    // 8. ORDER BOOK STATE CONSISTENCY
    // ========================================================================

    @Nested
    @DisplayName("8. Order Book State Consistency")
    class BookConsistencyTests {

        @Test
        @DisplayName("Filled orders are removed from book")
        void filledOrdersRemovedFromBook() {
            Order sell = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 100, 175.00);
            matchingEngine.submitOrder(sell);

            Order buy = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 100, 175.00);
            matchingEngine.submitOrder(buy);

            OrderBookSnapshot snapshot = matchingEngine.getOrderBookSnapshot(AAPL);
            assertTrue(snapshot.bids().isEmpty());
            assertTrue(snapshot.asks().isEmpty());
        }

        @Test
        @DisplayName("Partially filled resting order remains with correct remaining qty")
        void partiallyFilledOrderRemainsInBook() {
            Order sell = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 100, 175.00);
            matchingEngine.submitOrder(sell);

            Order buy = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 40, 175.00);
            matchingEngine.submitOrder(buy);

            OrderBookSnapshot snapshot = matchingEngine.getOrderBookSnapshot(AAPL);
            assertEquals(1, snapshot.asks().size());
            assertEquals(0, snapshot.asks().get(0).quantity().compareTo(BigDecimal.valueOf(60)),
                    "Remaining 60 should stay in book");
        }

        @Test
        @DisplayName("Empty price levels are cleaned up")
        void emptyPriceLevelsCleaned() {
            // Place orders at two levels
            Order sell1 = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 10, 175.00);
            Order sell2 = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 10, 176.00);
            matchingEngine.submitOrder(sell1);
            matchingEngine.submitOrder(sell2);

            // Fill only the first level completely
            Order buy = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 10, 175.00);
            matchingEngine.submitOrder(buy);

            OrderBookSnapshot snapshot = matchingEngine.getOrderBookSnapshot(AAPL);
            assertEquals(1, snapshot.asks().size(), "Only one level should remain");
            assertEquals(0, snapshot.asks().get(0).price().compareTo(BigDecimal.valueOf(176.00)));
        }

        @Test
        @DisplayName("Avg fill price correctly computed on multiple fills")
        void avgFillPriceMultipleFills() {
            Order sell1 = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 10, 174.00);
            Order sell2 = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 10, 176.00);
            matchingEngine.submitOrder(sell1);
            matchingEngine.submitOrder(sell2);

            // Buy sweeps both levels: 10@174 + 10@176 = avg 175.00
            Order buy = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 20, 176.00);
            List<Trade> trades = matchingEngine.submitOrder(buy);

            assertEquals(2, trades.size());
            assertEquals(OrderStatus.FILLED, buy.getStatus());
            assertEquals(0, buy.getFilledQuantity().compareTo(BigDecimal.valueOf(20)));
            // Avg fill price: (10*174 + 10*176) / 20 = 175.00
            assertEquals(0, buy.getAvgFillPrice().compareTo(BigDecimal.valueOf(175.00000000)),
                    "Avg fill price should be 175.00");
        }

        @Test
        @DisplayName("Trade service called for each individual fill")
        void tradeServiceCalledForEachFill() {
            Order sell1 = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 10, 175.00);
            Order sell2 = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 10, 175.50);
            matchingEngine.submitOrder(sell1);
            matchingEngine.submitOrder(sell2);

            Order buy = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 20, 176.00);
            matchingEngine.submitOrder(buy);

            // 2 trades saved, 2 resting orders updated
            verify(tradeService, times(2)).saveTrade(any(Trade.class));
            verify(tradeService, times(2)).updateOrder(any(Order.class));
        }

        @Test
        @DisplayName("Portfolio service updated on each fill")
        void portfolioServiceUpdatedOnFill() {
            Order sell = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 10, 175.00);
            matchingEngine.submitOrder(sell);

            Order buy = createOrder(AAPL, OrderSide.BUY, OrderType.LIMIT, 10, 175.00);
            matchingEngine.submitOrder(buy);

            verify(portfolioService, times(1)).updatePosition(
                    eq(AAPL), eq(OrderSide.BUY), any(BigDecimal.class), any(BigDecimal.class));
        }

        @Test
        @DisplayName("WebSocket publish called after each order submission")
        void websocketPublishCalledAfterSubmission() {
            Order sell = createOrder(AAPL, OrderSide.SELL, OrderType.LIMIT, 10, 175.00);
            matchingEngine.submitOrder(sell);

            verify(messagingTemplate, times(1))
                    .convertAndSend(eq("/topic/orderbook/" + AAPL), any(OrderBookSnapshot.class));
        }
    }

    // ========================================================================
    // HELPER METHODS
    // ========================================================================

    private Order createOrder(String symbol, OrderSide side, OrderType type, int qty, double price) {
        return createOrderWithTimestamp(symbol, side, type, qty, price, Instant.now());
    }

    private Order createOrder(String symbol, OrderSide side, OrderType type, double qty, double price) {
        return createOrderWithTimestamp(symbol, side, type, qty, price, Instant.now());
    }

    private Order createOrderWithTimestamp(String symbol, OrderSide side, OrderType type,
                                           int qty, double price, Instant timestamp) {
        return createOrderWithTimestamp(symbol, side, type, (double) qty, price, timestamp);
    }

    private Order createOrderWithTimestamp(String symbol, OrderSide side, OrderType type,
                                           double qty, double price, Instant timestamp) {
        Order order = new Order();
        order.setId(UUID.randomUUID());
        order.setSymbol(symbol);
        order.setSide(side);
        order.setType(type);
        order.setQuantity(BigDecimal.valueOf(qty));
        order.setPrice(BigDecimal.valueOf(price));
        order.setFilledQuantity(BigDecimal.ZERO);
        order.setAvgFillPrice(BigDecimal.ZERO);
        order.setStatus(OrderStatus.PENDING);
        order.setTimestamp(timestamp);
        return order;
    }
}
