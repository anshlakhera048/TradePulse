import { Injectable } from '@angular/core';
import { BehaviorSubject, Observable, combineLatest, map } from 'rxjs';
import { MarketTick } from '../models/trading.models';
import { WebSocketService } from './websocket.service';

export interface MarketState {
  [symbol: string]: MarketTick;
}

@Injectable({ providedIn: 'root' })
export class MarketDataService {
  private marketState$ = new BehaviorSubject<MarketState>({});
  private selectedSymbol$ = new BehaviorSubject<string>('AAPL');
  private priceHistory$ = new BehaviorSubject<Map<string, MarketTick[]>>(new Map());

  readonly state$: Observable<MarketState> = this.marketState$.asObservable();
  readonly symbol$: Observable<string> = this.selectedSymbol$.asObservable();

  readonly selectedTickerData$: Observable<MarketTick | null> = combineLatest([
    this.marketState$,
    this.selectedSymbol$
  ]).pipe(
    map(([state, symbol]) => state[symbol] || null)
  );

  readonly allTickers$: Observable<MarketTick[]> = this.marketState$.pipe(
    map(state => Object.values(state))
  );

  constructor(private wsService: WebSocketService) {
    this.wsService.marketData$.subscribe(tick => {
      const current = this.marketState$.value;
      this.marketState$.next({ ...current, [tick.symbol]: tick });

      // Maintain price history (last 100 ticks per symbol)
      const history = this.priceHistory$.value;
      const symbolHistory = history.get(tick.symbol) || [];
      symbolHistory.push(tick);
      if (symbolHistory.length > 100) {
        symbolHistory.shift();
      }
      history.set(tick.symbol, symbolHistory);
      this.priceHistory$.next(history);
    });
  }

  selectSymbol(symbol: string): void {
    this.selectedSymbol$.next(symbol);
  }

  getSelectedSymbol(): string {
    return this.selectedSymbol$.value;
  }

  getPriceHistory(symbol: string): Observable<MarketTick[]> {
    return this.priceHistory$.pipe(
      map(history => history.get(symbol) || [])
    );
  }

  getCurrentPrice(symbol: string): number | null {
    const state = this.marketState$.value;
    return state[symbol]?.price || null;
  }
}
