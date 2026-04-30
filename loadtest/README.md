# TradePulse Load Testing

## Prerequisites

1. **Install k6** — https://k6.io/docs/get-started/installation/
   ```powershell
   # Windows (Chocolatey)
   choco install k6
   # Or winget
   winget install k6 --source winget
   ```

2. **Start TradePulse backend**
   ```powershell
   cd backend
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=demo
   ```

## Running Tests

### Full load test (500 VUs, 5 minutes + spike)
```powershell
cd loadtest
k6 run k6-loadtest.js
```

### Quick smoke test (10 VUs, 30 seconds)
```powershell
k6 run --vus 10 --duration 30s k6-loadtest.js
```

### Custom configuration
```powershell
# Against a deployed server
k6 run -e BASE_URL=http://your-server:8080 -e WS_URL=ws://your-server:8080/ws/websocket k6-loadtest.js

# Output to JSON for analysis
k6 run --out json=results.json k6-loadtest.js

# Output to InfluxDB + Grafana dashboard
k6 run --out influxdb=http://localhost:8086/k6 k6-loadtest.js
```

### Run only REST scenario
```powershell
k6 run --scenario order_placement k6-loadtest.js
```

### Run only WebSocket scenario
```powershell
k6 run --scenario websocket_subscribers k6-loadtest.js
```

## Metrics Explained

| Metric | Description | Threshold |
|--------|-------------|-----------|
| `http_req_duration` | REST API response time | p95 < 500ms |
| `order_latency` | Order placement end-to-end | — |
| `ws_message_latency` | WebSocket message delivery time | p95 < 200ms |
| `order_success_rate` | % of orders that succeed | > 99% |
| `orders_placed` | Total successful orders | > 30,000 |
| `ws_messages_received` | Total WS messages received | — |
| `active_ws_connections` | Current open WS connections | — |

## Interpreting Results

k6 outputs a summary table like:
```
     ✓ order placed - status 200 or 201
     ✓ WebSocket connected successfully

     http_req_duration...........: avg=45ms  min=2ms  med=32ms  max=1200ms  p(90)=89ms  p(95)=145ms
     ws_message_latency..........: avg=12ms  min=1ms  med=8ms   max=350ms   p(90)=28ms  p(95)=52ms
     orders_placed...............: 42000     140/s
     order_success_rate..........: 99.8%
```

### Red flags:
- `p(95) > 500ms` on REST → backend saturated
- `ws_connection_errors` increasing → WebSocket broker overwhelmed
- `order_success_rate < 99%` → matching engine contention or DB bottleneck
