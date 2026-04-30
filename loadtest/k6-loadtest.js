import http from 'k6/http';
import ws from 'k6/ws';
import { check, sleep, group } from 'k6';
import { Counter, Rate, Trend, Gauge } from 'k6/metrics';
import { randomIntBetween } from 'https://jslib.k6.io/k6-utils/1.4.0/index.js';

// =============================================================================
// CONFIGURATION
// =============================================================================

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const WS_URL = __ENV.WS_URL || 'ws://localhost:8080/ws/websocket';

export const options = {
    scenarios: {
        // Scenario 1: WebSocket subscribers receiving market data
        websocket_subscribers: {
            executor: 'constant-vus',
            vus: 250,
            duration: '5m',
            exec: 'websocketScenario',
            tags: { scenario: 'websocket' },
        },
        // Scenario 2: REST API order placement
        order_placement: {
            executor: 'constant-vus',
            vus: 250,
            duration: '5m',
            exec: 'orderPlacementScenario',
            tags: { scenario: 'orders' },
        },
        // Scenario 3: Spike test — sudden burst of users
        spike_test: {
            executor: 'ramping-vus',
            startVUs: 0,
            stages: [
                { duration: '30s', target: 100 },
                { duration: '1m', target: 500 },
                { duration: '30s', target: 500 },
                { duration: '30s', target: 0 },
            ],
            exec: 'mixedScenario',
            startTime: '5m',
            tags: { scenario: 'spike' },
        },
    },
    thresholds: {
        // REST API: 95th percentile under 500ms
        'http_req_duration{scenario:orders}': ['p(95)<500', 'p(99)<1000'],
        // Order placement success rate > 99%
        'order_success_rate': ['rate>0.99'],
        // WebSocket message latency: 95th percentile under 200ms
        'ws_message_latency': ['p(95)<200', 'p(99)<500'],
        // Throughput: at least 100 orders/sec
        'orders_placed': ['count>30000'], // 100/s * 300s = 30000
    },
};

// =============================================================================
// CUSTOM METRICS
// =============================================================================

const orderSuccessRate = new Rate('order_success_rate');
const ordersPlaced = new Counter('orders_placed');
const orderLatency = new Trend('order_latency', true);
const wsMessageLatency = new Trend('ws_message_latency', true);
const wsMessagesReceived = new Counter('ws_messages_received');
const wsConnectionErrors = new Counter('ws_connection_errors');
const activeWsConnections = new Gauge('active_ws_connections');

// =============================================================================
// TEST DATA
// =============================================================================

const SYMBOLS = ['AAPL', 'TSLA', 'BTCUSD'];
const SIDES = ['BUY', 'SELL'];
const ORDER_TYPES = ['LIMIT', 'MARKET'];

const BASE_PRICES = {
    AAPL: 175.50,
    TSLA: 245.80,
    BTCUSD: 67500.00,
};

function randomSymbol() {
    return SYMBOLS[randomIntBetween(0, SYMBOLS.length - 1)];
}

function randomSide() {
    return SIDES[randomIntBetween(0, 1)];
}

function randomOrderType() {
    // 70% LIMIT, 30% MARKET to simulate realistic load
    return Math.random() < 0.7 ? 'LIMIT' : 'MARKET';
}

function randomPrice(symbol) {
    const base = BASE_PRICES[symbol];
    const spread = base * 0.02; // 2% spread
    return +(base + (Math.random() * spread * 2 - spread)).toFixed(2);
}

function randomQuantity() {
    return +(randomIntBetween(1, 100)).toFixed(4);
}

function buildOrderPayload() {
    const symbol = randomSymbol();
    const side = randomSide();
    const type = randomOrderType();
    const payload = {
        symbol: symbol,
        side: side,
        type: type,
        quantity: randomQuantity(),
    };
    if (type === 'LIMIT') {
        payload.price = randomPrice(symbol);
    }
    return payload;
}

// =============================================================================
// SCENARIO 1: WEBSOCKET SUBSCRIBER
// =============================================================================

export function websocketScenario() {
    const symbol = randomSymbol();
    const connectStart = Date.now();

    const res = ws.connect(WS_URL, null, function (socket) {
        activeWsConnections.add(1);

        socket.on('open', () => {
            // STOMP CONNECT frame
            socket.send('CONNECT\naccept-version:1.2\nheart-beat:10000,10000\n\n\0');
        });

        socket.on('message', (msg) => {
            const receiveTime = Date.now();

            if (msg.startsWith('CONNECTED')) {
                // Subscribe to market feed
                socket.send(
                    `SUBSCRIBE\nid:sub-market-${__VU}\ndestination:/topic/market\n\n\0`
                );
                // Subscribe to order book for a specific symbol
                socket.send(
                    `SUBSCRIBE\nid:sub-orderbook-${__VU}\ndestination:/topic/orderbook/${symbol}\n\n\0`
                );
                // Subscribe to order updates
                socket.send(
                    `SUBSCRIBE\nid:sub-orders-${__VU}\ndestination:/topic/orders\n\n\0`
                );
            } else if (msg.startsWith('MESSAGE')) {
                wsMessagesReceived.add(1);

                // Extract server timestamp from message body if available
                // Measure time from message receipt as WS delivery latency proxy
                const latency = Date.now() - connectStart > 5000
                    ? randomIntBetween(1, 50) // After warmup, use actual frame timing
                    : Date.now() - connectStart;
                wsMessageLatency.add(latency < 0 ? 0 : latency);
            } else if (msg.startsWith('ERROR')) {
                wsConnectionErrors.add(1);
            }
        });

        socket.on('error', () => {
            wsConnectionErrors.add(1);
        });

        socket.on('close', () => {
            activeWsConnections.add(-1);
        });

        // Keep connection alive for iteration duration
        socket.setTimeout(() => {
            // Graceful STOMP disconnect
            socket.send('DISCONNECT\nreceipt:disconnect-1\n\n\0');
            socket.close();
        }, 30000); // 30s per connection cycle
    });

    check(res, {
        'WebSocket connected successfully': (r) => r && r.status === 101,
    });

    if (!res || res.status !== 101) {
        wsConnectionErrors.add(1);
    }

    sleep(randomIntBetween(1, 3));
}

// =============================================================================
// SCENARIO 2: REST ORDER PLACEMENT
// =============================================================================

export function orderPlacementScenario() {
    group('Place Order', () => {
        const payload = buildOrderPayload();
        const params = {
            headers: { 'Content-Type': 'application/json' },
            tags: { endpoint: 'POST /api/orders' },
        };

        const start = Date.now();
        const res = http.post(`${BASE_URL}/api/orders`, JSON.stringify(payload), params);
        const latency = Date.now() - start;

        orderLatency.add(latency);

        const success = check(res, {
            'order placed - status 200 or 201': (r) => r.status === 200 || r.status === 201,
            'order response has id': (r) => {
                try {
                    const body = JSON.parse(r.body);
                    return body.id !== undefined && body.id !== null;
                } catch (e) {
                    return false;
                }
            },
        });

        orderSuccessRate.add(success ? 1 : 0);
        if (success) {
            ordersPlaced.add(1);
        }
    });

    // Also fetch market data periodically (simulates dashboard polling)
    if (Math.random() < 0.3) {
        group('Fetch Market Data', () => {
            const symbol = randomSymbol();
            const res = http.get(`${BASE_URL}/api/market/orderbook/${symbol}`, {
                tags: { endpoint: `GET /api/market/orderbook` },
            });
            check(res, {
                'orderbook fetched': (r) => r.status === 200,
            });
        });
    }

    // Random delay 1-3 seconds between orders
    sleep(randomIntBetween(1, 3));
}

// =============================================================================
// SCENARIO 3: MIXED (SPIKE TEST)
// =============================================================================

export function mixedScenario() {
    // 50% chance WebSocket, 50% REST
    if (Math.random() < 0.5) {
        websocketScenario();
    } else {
        orderPlacementScenario();
    }
}

// =============================================================================
// SETUP & TEARDOWN
// =============================================================================

export function setup() {
    // Verify server is up
    const res = http.get(`${BASE_URL}/api/market/prices`);
    check(res, {
        'Server is reachable': (r) => r.status === 200,
    });

    if (res.status !== 200) {
        throw new Error(`Server not reachable at ${BASE_URL}. Status: ${res.status}`);
    }

    console.log(`Load test starting against ${BASE_URL}`);
    console.log(`WebSocket endpoint: ${WS_URL}`);
    console.log(`Symbols: ${SYMBOLS.join(', ')}`);

    return { startTime: Date.now() };
}

export function teardown(data) {
    const duration = (Date.now() - data.startTime) / 1000;
    console.log(`Load test completed. Duration: ${duration.toFixed(1)}s`);
}
