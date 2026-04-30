# TradePulse — Deep Dive (Interview Preparation)

This document provides an exhaustive technical walkthrough of TradePulse, designed for system design interviews, code reviews, and architecture discussions.

---

## 1. System Overview

TradePulse is a **real-time trading simulation platform** that demonstrates:
- Full-duplex WebSocket communication for sub-second market data delivery
- A custom in-memory order matching engine with price-time priority
- Reactive frontend state management with Angular Signals-compatible patterns
- Containerized deployment with Docker multi-stage builds

**Core flow:**
1. `MarketDataSimulator` generates synthetic prices using Geometric Brownian Motion at 200ms intervals
2. Prices are broadcast to all connected clients via STOMP WebSocket
3. Users submit orders through the REST API
4. `MatchingEngine` matches incoming orders against the resting book
5. Executions (trades) update positions and P&L in real time
6. Order book snapshots are pushed to subscribers after each state change

---

## 2. Matching Engine — Design & Implementation

### Data Structure

```java
// Per symbol, per side
private final Map<String, TreeMap<BigDecimal, LinkedList<Order>>> bids; // descending
private final Map<String, TreeMap<BigDecimal, LinkedList<Order>>> asks; // ascending (natural)
private final Map<String, ReentrantLock> symbolLocks;
```

**Why TreeMap + LinkedList?**
- `TreeMap` provides O(log n) best-price lookup (`firstEntry()`) and ordered iteration
- `LinkedList` at each price level gives O(1) FIFO insertion and removal
- Combined: **price-time priority** — best price first, earliest order first at same price

### Concurrency Model

- One `ReentrantLock` per symbol (stored in `ConcurrentHashMap`)
- Orders for different symbols execute in parallel with zero contention
- Orders for the same symbol are serialized — guarantees deterministic matching
- Lock granularity chosen over global lock to maximize throughput in multi-symbol scenarios

### Order Types

| Type | Behavior |
|------|----------|
| MARKET | Executes immediately at best available price(s). Sweeps multiple price levels if needed. Rejected if no liquidity. |
| LIMIT | If crossing the spread → immediate match. Otherwise → rests in the book at the specified price. |

### Matching Algorithm

```
submitOrder(order):
  lock(symbol)
  try:
    if order.type == MARKET:
      matchMarketOrder(order)
    else:
      matchLimitOrder(order)
  finally:
    unlock(symbol)
    publishOrderBook(symbol)

matchLimitOrder(order):
  matchAgainstBook(order, oppositeBook)
  if order.remainingQty > 0:
    addToBook(order)  // rests as maker

matchAgainstBook(order, book):
  while order.remainingQty > 0 AND book not empty:
    bestEntry = book.firstEntry()
    if order is BUY and bestEntry.price > order.price: break  // no cross
    if order is SELL and bestEntry.price < order.price: break
    queue = bestEntry.value
    while queue not empty AND order.remainingQty > 0:
      resting = queue.peek()
      fillQty = min(order.remainingQty, resting.remainingQty)
      executeTrade(order, resting, fillQty, resting.price)
      if resting.remainingQty == 0: queue.poll()
    if queue.isEmpty(): book.remove(bestEntry.price)
```

### Trade Execution Side Effects

Each `executeTrade()` call:
1. Persists a `Trade` entity (buyer, seller, price, quantity, timestamp)
2. Updates both orders' `filledQuantity` and `status` (PARTIALLY_FILLED or FILLED)
3. Calls `PortfolioService.updatePosition()` for P&L tracking
4. Broadcasts order status updates via `/topic/orders`

### Edge Cases Handled

- **Self-trade**: Not prevented (simulation context; production would need self-trade prevention)
- **Partial fills across levels**: Market order sweeps ascending/descending price levels
- **Zero liquidity**: Market orders are rejected with REJECTED status
- **Concurrent same-symbol**: Serialized by lock — no race conditions
- **Average fill price**: Computed as weighted average across all partial fills

---

## 3. Market Data Simulator

### Geometric Brownian Motion (GBM)

```
dS = μ·S·dt + σ·S·dW

Where:
  S  = current price
  μ  = drift (set to 0 for neutral simulation)
  σ  = volatility (per-asset: 0.02 for equities, 0.05 for crypto)
  dW = Wiener process increment = √dt · N(0,1)
  dt = tick interval / seconds_per_day
```

Implementation:
```java
double change = volatility * price * random.nextGaussian();
double newPrice = Math.max(price + change, 0.01); // floor at 1 cent
```

### Scheduling

- Uses `@Scheduled(fixedRateString = "${tradepulse.market.tick-interval-ms}")`
- Each tick generates a new price for ALL configured symbols
- Publishes `MarketTick(symbol, price, change, changePercent, volume, timestamp)` to:
  - `/topic/market` (all subscribers)
  - `/topic/market/{symbol}` (symbol-specific subscribers)

---

## 4. WebSocket Communication

### Protocol Stack

```
Client (Browser)
  └── SockJS (fallback transport)
       └── STOMP 1.2 (message framing)
            └── Spring MessageBroker (simple in-memory broker)
```

### Configuration

```java
@Override
public void configureMessageBroker(MessageBrokerRegistry config) {
    config.enableSimpleBroker("/topic");   // server → client
    config.setApplicationDestinationPrefixes("/app");  // client → server
}

@Override
public void registerStompEndpoints(StompEndpointRegistry registry) {
    registry.addEndpoint("/ws").setAllowedOriginPatterns("*").withSockJS();
}
```

### Topics & Their Publishers

| Topic | Publisher | Frequency |
|-------|-----------|-----------|
| `/topic/market` | MarketDataSimulator | Every 200ms |
| `/topic/market/{symbol}` | MarketDataSimulator | Every 200ms |
| `/topic/orderbook/{symbol}` | MatchingEngine | On every order state change |
| `/topic/orders` | OrderService | On order placement/fill/cancel |

### Why STOMP over raw WebSocket?

- Topic-based pub/sub without custom routing logic
- Built-in message framing (headers + body)
- Spring's `SimpMessagingTemplate` integrates seamlessly
- SockJS provides automatic fallback (long-polling, streaming) for legacy browsers

---

## 5. REST API Design

### Principles

- **Resource-oriented URLs**: `/api/orders`, `/api/market/prices`, `/api/portfolio/positions`
- **Appropriate HTTP status codes**: 201 for creation, 404 for missing, 409 for state conflicts
- **Validation at boundary**: `@Valid` on request DTOs with Jakarta Bean Validation
- **Consistent error responses**: `GlobalExceptionHandler` maps exceptions to structured JSON

### DTO Pattern (Java Records)

```java
public record OrderRequest(
    @NotBlank String symbol,
    @NotNull OrderSide side,
    @NotNull OrderType type,
    @Positive int quantity,
    @PositiveOrZero BigDecimal price  // nullable for MARKET orders
) {}
```

Records provide:
- Immutability (thread-safe DTOs)
- Auto-generated equals/hashCode/toString
- Compact syntax for data carriers

---

## 6. Frontend Architecture

### State Management Pattern

No NgRx or external store — uses **service-with-BehaviorSubject** pattern:

```typescript
@Injectable({ providedIn: 'root' })
export class MarketDataService {
  private pricesSubject = new BehaviorSubject<Map<string, MarketTick>>(new Map());
  prices$ = this.pricesSubject.asObservable();

  private selectedSymbolSubject = new BehaviorSubject<string>('AAPL');
  selectedSymbol$ = this.selectedSymbolSubject.asObservable();

  // Derived state
  selectedPrice$ = combineLatest([this.prices$, this.selectedSymbol$]).pipe(
    map(([prices, symbol]) => prices.get(symbol))
  );
}
```

**Why not NgRx?**
- App has ~4 state slices with simple update patterns
- BehaviorSubject gives the same reactive guarantees without boilerplate
- Services are tree-shakeable and testable without store infrastructure

### Change Detection Strategy

All components use `changeDetection: ChangeDetectionStrategy.OnPush`:
- Components only re-render when `@Input()` references change or an Observable emits
- Combined with `async` pipe: automatic subscription management + change detection trigger
- `trackBy` functions on all lists prevent DOM recreation

### Chart Integration (ECharts)

```typescript
// Incremental update — does NOT replace entire dataset
this.chartInstance.setOption({
  series: [{ data: this.priceHistory }]
}, { notMerge: false });  // merge mode
```

- Keeps last 60 data points (sliding window)
- `notMerge: false` tells ECharts to merge new data into existing config
- Avoids expensive full chart teardown/rebuild on every tick

### Module Structure (Standalone Components)

```
app/
├── core/           # Singleton services, interceptors, guards
├── modules/        # Feature areas (lazy-loaded routes)
│   ├── dashboard/  # Composition of shared components
│   ├── market/     # Market table + chart
│   ├── orders/     # Order form + history
│   └── portfolio/  # Positions + P&L
└── shared/         # Reusable presentational components
```

Each route is lazy-loaded via `loadComponent`:
```typescript
{ path: 'dashboard', loadComponent: () => import('./modules/dashboard/dashboard.component').then(m => m.DashboardComponent) }
```

---

## 7. Database Design

### Entity Relationships

```
Order (1) ──── (*) Trade ──── (1) Order
  │                              │
  │ buyOrderId                   │ sellOrderId
  │                              │
  └──────────── Trade ───────────┘

Position
  └── symbol (unique)
  └── quantity, avgCost, realizedPnl
```

### Indexes

```java
@Table(indexes = {
    @Index(name = "idx_order_symbol", columnList = "symbol"),
    @Index(name = "idx_order_status", columnList = "status"),
    @Index(name = "idx_order_timestamp", columnList = "timestamp")
})
```

### Why H2 for Development?

- Zero configuration (in-memory, auto-create schema)
- Identical JPA/Hibernate interface as PostgreSQL
- Fast test execution (no external dependency)
- Production switches to PostgreSQL via environment variables in Docker Compose

---

## 8. Concurrency & Thread Safety

| Component | Strategy |
|-----------|----------|
| MatchingEngine | `ReentrantLock` per symbol in `ConcurrentHashMap` |
| MarketDataSimulator | Single `@Scheduled` thread; `ConcurrentHashMap` for prices |
| WebSocket broadcasts | Spring's `SimpMessagingTemplate` is thread-safe |
| JPA writes | Transactional; Spring manages connection pool |
| Frontend Observables | Single-threaded (JS event loop); no race conditions |

### Potential Interview Questions

**Q: What happens if two orders for the same symbol arrive simultaneously?**
A: The `ReentrantLock` for that symbol serializes them. The first to acquire the lock matches first. The second sees the updated book state.

**Q: Could the matching engine become a bottleneck?**
A: In production, yes — at high throughput the per-symbol lock creates sequential processing. Solutions: lock-free ring buffers (LMAX Disruptor pattern), or event sourcing with single-writer per symbol.

**Q: Why not use `synchronized` instead of `ReentrantLock`?**
A: `ReentrantLock` allows try-lock with timeout, fair ordering option, and multiple condition variables — more flexibility for future enhancements.

---

## 9. Error Handling Strategy

### Backend

```java
@RestControllerAdvice
public class GlobalExceptionHandler {
    // IllegalArgumentException → 400 (bad input)
    // IllegalStateException   → 409 (conflict, e.g., canceling filled order)
    // MethodArgumentNotValid  → 400 (validation failures, field-level errors)
    // Exception               → 500 (unexpected — logs full stack trace)
}
```

### Frontend

```typescript
// Functional HTTP interceptor
export const errorInterceptor: HttpInterceptorFn = (req, next) =>
  next(req).pipe(
    catchError((error: HttpErrorResponse) => {
      const message = mapErrorToUserMessage(error);
      // Could show snackbar or emit to error service
      return throwError(() => error);
    })
  );
```

---

## 10. Deployment Architecture

### Docker Multi-Stage Builds

**Backend (Temurin 17):**
```dockerfile
FROM eclipse-temurin:17-jdk-alpine AS build   # Build with JDK + Maven
FROM eclipse-temurin:17-jre-alpine             # Run with minimal JRE
```

**Frontend (Node → Nginx):**
```dockerfile
FROM node:18-alpine AS build     # npm ci + ng build
FROM nginx:alpine                # Serve static assets + reverse proxy
```

### Docker Compose Topology

```
┌──────────┐     ┌──────────┐     ┌──────────┐
│ frontend │────▶│ backend  │────▶│ postgres │
│ (nginx)  │:80  │ (Spring) │:8080│          │:5432
└──────────┘     └──────────┘     └──────────┘
     │                                   │
     └── /api, /ws proxy ───────────────▶│
```

### Environment Variables

Secrets are externalized via `.env` file (not hardcoded):
```
POSTGRES_DB=tradepulse
POSTGRES_USER=tradepulse
POSTGRES_PASSWORD=<secure-value>
```

---

## 11. Testing Strategy

### Unit Tests (JUnit 5 + Mockito)

Focus: `MatchingEngine` — the most complex component.

| Test Category | What It Validates |
|--------------|-------------------|
| Full match | Two crossing orders produce a trade, both FILLED |
| Partial fill | Larger resting order partially consumed |
| Multi-level sweep | Market order fills across multiple price levels |
| Price-time priority | Earlier order at same price fills first |
| No liquidity | Market order with empty book → REJECTED |
| Concurrent submission | 100 threads submitting orders → no data corruption |
| Book state consistency | After matching, order book reflects correct remaining quantities |

### E2E Tests (Playwright)

- Navigate to dashboard, verify real-time price updates render
- Place a limit order, verify it appears in order history
- Verify WebSocket connection indicator shows connected state

### Load Tests (k6)

- Simulate concurrent order submissions
- Measure response times under load
- Validate no HTTP 5xx errors under stress

---

## 12. Design Decisions & Trade-Offs

| Decision | Rationale | Trade-Off |
|----------|-----------|-----------|
| In-memory matching engine | Ultra-low latency, no DB round-trip during matching | State lost on restart (acceptable for simulation) |
| TreeMap for price levels | O(log n) ordered access; natural fit for bid/ask books | Higher memory than array-based (acceptable for 10 symbols) |
| BehaviorSubject over NgRx | Simpler for 4 state slices, less boilerplate | No dev-tools time-travel debugging |
| H2 in dev, PostgreSQL in prod | Zero-config development, production-grade persistence | Schema drift risk (mitigated by Hibernate ddl-auto) |
| STOMP over raw WebSocket | Topic routing, SockJS fallback, Spring integration | Slightly higher overhead than raw frames |
| OnPush everywhere | Eliminates unnecessary change detection cycles | Requires explicit `markForCheck()` or async pipe |
| Per-symbol locks | Parallel matching for different symbols | Serial for same symbol (bottleneck at extreme volume) |
| GBM price model | Realistic statistical properties (log-normal returns) | Not market-microstructure accurate |
| Java records for DTOs | Immutable, concise, auto-equals | Cannot extend; no builder pattern out of box |
| Lazy-loaded routes | Smaller initial bundle; faster first paint | Slightly slower navigation to first visit of each route |

---

## Interview Talking Points

1. **"Walk me through what happens when a user clicks Buy"** — Form submission → HTTP POST → validation → MatchingEngine.submitOrder() → lock acquire → match against asks → executeTrade() → persist → broadcast via WebSocket → frontend Observable emits → UI updates via OnPush

2. **"How would you scale this?"** — Partition by symbol across matching engine instances. Use Kafka for order routing. Replace simple STOMP broker with RabbitMQ/Redis. Add read replicas for query-heavy portfolio views.

3. **"What's the worst-case latency path?"** — Market order that sweeps N price levels: O(N × orders_at_level). Mitigated by typical market having concentrated liquidity at best prices.

4. **"How do you ensure no data loss?"** — Currently: H2 in-memory = volatile. Production: PostgreSQL with WAL. For matching state: could add event sourcing with replay capability.

5. **"Why not use a message queue between API and matching engine?"** — For a simulation with single-node deployment, direct method call is simpler and lower latency. At scale, a queue (Kafka/Disruptor) would decouple and provide backpressure.
