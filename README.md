# TradePulse — Real-Time Trading Dashboard

A full-stack real-time trading simulation platform featuring a custom in-memory order matching engine, live market data via WebSocket, and an Angular dashboard with streaming charts and order book visualization.

![Java 17](https://img.shields.io/badge/Java-17-blue)
![Spring Boot 3.2](https://img.shields.io/badge/Spring%20Boot-3.2.4-green)
![Angular 17](https://img.shields.io/badge/Angular-17-red)
![WebSocket](https://img.shields.io/badge/Protocol-WebSocket%20STOMP-purple)

---

## Architecture

```
┌─────────────────────────────────────────────────────────────────┐
│                        Angular 17 SPA                           │
│  ┌──────────┐  ┌──────────┐  ┌───────────┐  ┌──────────────┐  │
│  │Dashboard │  │ Market   │  │  Orders   │  │  Portfolio   │  │
│  │Component │  │Component │  │ Component │  │  Component   │  │
│  └────┬─────┘  └────┬─────┘  └─────┬─────┘  └──────┬───────┘  │
│       │              │              │               │           │
│  ┌────┴──────────────┴──────────────┴───────────────┴────────┐  │
│  │              RxJS Services (BehaviorSubject State)         │  │
│  └───────────────────────────┬───────────────────────────────┘  │
└──────────────────────────────┼──────────────────────────────────┘
                               │ HTTP + WebSocket (STOMP/SockJS)
┌──────────────────────────────┼──────────────────────────────────┐
│                    Spring Boot 3.2 Backend                       │
│  ┌───────────┐  ┌───────────────────┐  ┌────────────────────┐  │
│  │REST API   │  │ WebSocket Broker  │  │ Market Simulator   │  │
│  │Controllers│  │ (STOMP + SockJS)  │  │ (GBM Price Model)  │  │
│  └─────┬─────┘  └─────────┬─────────┘  └────────┬───────────┘  │
│        │                   │                     │              │
│  ┌─────┴───────────────────┴─────────────────────┴───────────┐  │
│  │                   Matching Engine                          │  │
│  │   TreeMap<Price, LinkedList<Order>> per symbol per side    │  │
│  │   ReentrantLock per symbol · Price-Time Priority (FIFO)   │  │
│  └───────────────────────────┬───────────────────────────────┘  │
│                              │                                   │
│  ┌───────────────────────────┴───────────────────────────────┐  │
│  │         JPA Repositories (H2 dev / PostgreSQL prod)       │  │
│  └───────────────────────────────────────────────────────────┘  │
└─────────────────────────────────────────────────────────────────┘
```

## Tech Stack

| Layer | Technology |
|-------|-----------|
| Frontend | Angular 17 (Standalone), Angular Material, ECharts (ngx-echarts), RxJS 7.8 |
| Backend | Spring Boot 3.2.4, Java 17, Spring WebSocket (STOMP/SockJS) |
| Matching Engine | Custom in-memory: TreeMap + LinkedList, ReentrantLock per symbol |
| Database | H2 (development), PostgreSQL 15 (production) |
| Real-Time | STOMP over SockJS, server-push market data at 200ms intervals |
| Containerization | Docker multi-stage builds, Docker Compose orchestration |
| Testing | JUnit 5 + Mockito (unit), Playwright (E2E), k6 (load) |

## Features

- **Real-time market data** — Geometric Brownian Motion simulator with configurable volatility per asset
- **Order matching engine** — Price-time priority, supports MARKET and LIMIT orders, partial fills
- **Live order book** — Depth visualization with bid/ask spread indicator
- **Streaming price charts** — ECharts with incremental merge updates (no full re-renders)
- **Portfolio tracking** — Real-time unrealized P&L calculation with position management
- **10 instruments** — AAPL, TSLA, GOOGL, MSFT, AMZN, BTCUSD, ETHUSD, NVDA, META, NFLX
- **Dark theme** — Full Angular Material dark palette with custom scrollbars

## Getting Started

### Prerequisites

- Java 17+
- Node.js 18+
- npm 9+
- (Optional) Docker & Docker Compose

### Quick Start

```bash
# Terminal 1 — Backend
cd backend
mvnw.cmd spring-boot:run          # Windows
./mvnw spring-boot:run            # Linux/macOS

# Terminal 2 — Frontend
cd frontend
npm install
npm start
```

Open **http://localhost:4200**. The frontend proxies `/api` and `/ws` to `localhost:8080`.

### Docker Compose (Production)

```bash
cp .env.example .env
# Edit .env with secure credentials
docker-compose up --build
```

Access at **http://localhost:4200**.

### Demo Mode

Pre-loads sample orders into the order book:

```bash
cd backend
mvnw.cmd spring-boot:run --spring.profiles.active=demo
```

## API Reference

### Market Data

| Method | Endpoint | Description |
|--------|----------|-------------|
| GET | `/api/market/prices` | All current prices |
| GET | `/api/market/prices/{symbol}` | Price for a single symbol |
| GET | `/api/market/orderbook/{symbol}` | Order book snapshot (bids + asks) |

### Orders

| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | `/api/orders` | Place order (returns `201 Created`) |
| GET | `/api/orders` | List all orders (optional `?symbol=`) |
| GET | `/api/orders/{id}` | Get order by ID |
| DELETE | `/api/orders/{id}` | Cancel an open order |

**Request body (POST /api/orders):**
```json
{
  "symbol": "AAPL",
  "side": "BUY",
  "type": "LIMIT",
  "quantity": 10,
  "price": 175.00
}
```

### Portfolio

| Method | Endpoint | Description |
|--------|----------|-------------|
| GET | `/api/portfolio/positions` | All positions with live P&L |
| GET | `/api/portfolio/positions/{symbol}` | Position for a specific symbol |

### Trades

| Method | Endpoint | Description |
|--------|----------|-------------|
| GET | `/api/trades` | Recent trades (optional `?symbol=&limit=`) |

### WebSocket Topics

Connect via SockJS at `/ws`, then subscribe:

| Topic | Payload |
|-------|---------|
| `/topic/market` | `MarketTick` — all symbols |
| `/topic/market/{symbol}` | `MarketTick` — single symbol |
| `/topic/orderbook/{symbol}` | `OrderBookSnapshot` |
| `/topic/orders` | `OrderResponse` — status changes |

## Project Structure

```
TradePulse/
├── backend/
│   ├── src/main/java/com/tradepulse/
│   │   ├── config/         # WebSocket, CORS, MarketProperties, SampleDataLoader
│   │   ├── controller/     # REST endpoints (Order, Market, Portfolio, Trade)
│   │   ├── dto/            # Request/response records
│   │   ├── exception/      # Global exception handler
│   │   ├── model/          # JPA entities (Order, Trade, Position) + enums
│   │   ├── repository/     # Spring Data JPA interfaces
│   │   └── service/        # MatchingEngine, MarketDataSimulator, OrderService, etc.
│   ├── src/test/            # JUnit 5 + Mockito tests
│   └── pom.xml
├── frontend/
│   ├── src/app/
│   │   ├── core/           # Services (WebSocket, MarketData, Order, Portfolio)
│   │   ├── modules/        # Feature modules (dashboard, market, orders, portfolio)
│   │   └── shared/         # Reusable components (price-chart, order-book)
│   ├── angular.json
│   └── package.json
├── e2e/                     # Playwright E2E tests
├── loadtest/                # k6 load test scripts
├── docker-compose.yml
└── .env.example
```

## Configuration

`backend/src/main/resources/application.yml`:

```yaml
tradepulse:
  market:
    symbols: AAPL,TSLA,GOOGL,MSFT,AMZN,BTCUSD,ETHUSD,NVDA,META,NFLX
    tick-interval-ms: 200
    initial-prices:
      AAPL: 175.50
      TSLA: 245.00
      BTCUSD: 43250.00
      # ...
```

## Testing

```bash
# Unit tests
cd backend && mvnw.cmd test

# E2E tests (requires running app)
cd e2e && npm install && npx playwright test

# Load tests (requires running app + k6 installed)
cd loadtest && k6 run k6-loadtest.js
```

## Performance Characteristics

| Metric | Value |
|--------|-------|
| Market tick interval | 200ms (configurable) |
| Matching engine complexity | O(log n) per price level lookup |
| Frontend change detection | OnPush (zero unnecessary re-renders) |
| Chart updates | Incremental merge (ECharts `notMerge: false`) |
| WebSocket delivery | < 50ms local |

## License

MIT
