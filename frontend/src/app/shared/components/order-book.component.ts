import { Component, ChangeDetectionStrategy, OnDestroy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { MatCardModule } from '@angular/material/card';
import { BehaviorSubject, Observable, Subject, switchMap, takeUntil } from 'rxjs';
import { MarketDataService } from '@core/services/market-data.service';
import { WebSocketService } from '@core/services/websocket.service';
import { OrderBookSnapshot, OrderBookLevel } from '@core/models/trading.models';
import { HttpClient } from '@angular/common/http';
import { environment } from '@env/environment';

@Component({
  selector: 'app-order-book',
  standalone: true,
  imports: [CommonModule, MatCardModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <mat-card class="orderbook-card">
      <mat-card-header>
        <mat-card-title>Order Book — {{ selectedSymbol$ | async }}</mat-card-title>
      </mat-card-header>
      <mat-card-content>
        @if (orderBook$ | async; as book) {
          <div class="orderbook-container">
            <div class="orderbook-section asks">
              <div class="section-header">Asks (Sell)</div>
              @for (level of book.asks.slice(0, 10).reverse(); track level.price) {
                <div class="orderbook-row ask-row">
                  <span class="price mono negative">{{ level.price | number:'1.2-2' }}</span>
                  <span class="quantity mono">{{ level.quantity | number:'1.0-4' }}</span>
                  <div class="depth-bar ask-bar"
                       [style.width.%]="getDepthPercent(level, book.asks)"></div>
                </div>
              }
            </div>

            <div class="spread-indicator">
              @if (book.asks.length > 0 && book.bids.length > 0) {
                <span class="mono">Spread: {{ (book.asks[0].price - book.bids[0].price) | number:'1.2-2' }}</span>
              }
            </div>

            <div class="orderbook-section bids">
              <div class="section-header">Bids (Buy)</div>
              @for (level of book.bids.slice(0, 10); track level.price) {
                <div class="orderbook-row bid-row">
                  <span class="price mono positive">{{ level.price | number:'1.2-2' }}</span>
                  <span class="quantity mono">{{ level.quantity | number:'1.0-4' }}</span>
                  <div class="depth-bar bid-bar"
                       [style.width.%]="getDepthPercent(level, book.bids)"></div>
                </div>
              }
            </div>
          </div>
        } @else {
          <div class="empty-state">
            <p>No order book data. Place limit orders to populate.</p>
          </div>
        }
      </mat-card-content>
    </mat-card>
  `,
  styles: [`
    .orderbook-card { height: 100%; overflow: auto; }
    .orderbook-container { display: flex; flex-direction: column; gap: 4px; }
    .section-header {
      font-size: 11px;
      text-transform: uppercase;
      color: #78909c;
      padding: 4px 0;
      letter-spacing: 1px;
    }
    .orderbook-row {
      display: flex;
      align-items: center;
      padding: 3px 8px;
      position: relative;
      border-radius: 2px;
    }
    .price { width: 45%; z-index: 1; }
    .quantity { width: 45%; text-align: right; z-index: 1; }
    .depth-bar {
      position: absolute;
      top: 0;
      right: 0;
      bottom: 0;
      border-radius: 2px;
    }
    .ask-bar { background: rgba(255, 23, 68, 0.1); }
    .bid-bar { background: rgba(0, 200, 83, 0.1); }
    .spread-indicator {
      text-align: center;
      padding: 6px;
      color: #78909c;
      font-size: 12px;
      border-top: 1px solid var(--color-border);
      border-bottom: 1px solid var(--color-border);
    }
    .mono { font-family: 'Roboto Mono', monospace; font-size: 12px; }
    .empty-state { text-align: center; padding: 24px; color: #78909c; }
  `]
})
export class OrderBookComponent implements OnDestroy {
  private destroy$ = new Subject<void>();
  selectedSymbol$: Observable<string>;
  orderBook$ = new BehaviorSubject<OrderBookSnapshot | null>(null);

  constructor(
    private marketDataService: MarketDataService,
    private wsService: WebSocketService,
    private http: HttpClient
  ) {
    this.selectedSymbol$ = this.marketDataService.symbol$;

    // Fetch initial order book and subscribe to updates
    this.marketDataService.symbol$.pipe(
      takeUntil(this.destroy$),
      switchMap(symbol => {
        // Fetch initial snapshot
        this.http.get<OrderBookSnapshot>(`${environment.apiUrl}/market/orderbook/${symbol}`)
          .subscribe(book => this.orderBook$.next(book));

        // Subscribe to real-time updates
        return this.wsService.subscribeToOrderBook(symbol);
      })
    ).subscribe(book => {
      this.orderBook$.next(book);
    });
  }

  getDepthPercent(level: OrderBookLevel, levels: OrderBookLevel[]): number {
    if (levels.length === 0) return 0;
    const maxQty = Math.max(...levels.map(l => l.quantity));
    return maxQty > 0 ? (level.quantity / maxQty) * 100 : 0;
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }
}
