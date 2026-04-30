import { Injectable, OnDestroy } from '@angular/core';
import { BehaviorSubject, Observable, Subject, filter, map } from 'rxjs';
import { Client, IMessage, StompSubscription } from '@stomp/stompjs';
import SockJS from 'sockjs-client';
import { environment } from '@env/environment';
import { MarketTick, OrderBookSnapshot, OrderResponse } from '../models/trading.models';

@Injectable({ providedIn: 'root' })
export class WebSocketService implements OnDestroy {
  private client: Client;
  private connected$ = new BehaviorSubject<boolean>(false);
  private subscriptions: StompSubscription[] = [];

  private marketTickSubject = new Subject<MarketTick>();
  private orderBookSubject = new Subject<OrderBookSnapshot>();
  private orderUpdateSubject = new Subject<OrderResponse>();

  readonly marketData$: Observable<MarketTick> = this.marketTickSubject.asObservable();
  readonly orderBook$: Observable<OrderBookSnapshot> = this.orderBookSubject.asObservable();
  readonly orderUpdates$: Observable<OrderResponse> = this.orderUpdateSubject.asObservable();
  readonly isConnected$: Observable<boolean> = this.connected$.asObservable();

  constructor() {
    this.client = new Client({
      webSocketFactory: () => new SockJS(environment.wsUrl) as any,
      reconnectDelay: 5000,
      heartbeatIncoming: 4000,
      heartbeatOutgoing: 4000,
      debug: (msg) => {
        if (!environment.production) {
          // console.debug('[STOMP]', msg);
        }
      }
    });

    this.client.onConnect = () => {
      this.connected$.next(true);
      this.subscribeToTopics();
    };

    this.client.onDisconnect = () => {
      this.connected$.next(false);
    };

    this.client.onStompError = (frame) => {
      console.error('STOMP error:', frame.headers['message']);
      this.connected$.next(false);
    };

    this.client.activate();
  }

  private subscribeToTopics(): void {
    // Market data stream
    const marketSub = this.client.subscribe('/topic/market', (message: IMessage) => {
      const tick: MarketTick = JSON.parse(message.body);
      this.marketTickSubject.next(tick);
    });
    this.subscriptions.push(marketSub);

    // Order updates stream
    const orderSub = this.client.subscribe('/topic/orders', (message: IMessage) => {
      const order: OrderResponse = JSON.parse(message.body);
      this.orderUpdateSubject.next(order);
    });
    this.subscriptions.push(orderSub);
  }

  subscribeToOrderBook(symbol: string): Observable<OrderBookSnapshot> {
    const subject = new Subject<OrderBookSnapshot>();

    if (this.client.connected) {
      const sub = this.client.subscribe(`/topic/orderbook/${symbol}`, (message: IMessage) => {
        const snapshot: OrderBookSnapshot = JSON.parse(message.body);
        subject.next(snapshot);
      });
      this.subscriptions.push(sub);
    }

    return subject.asObservable();
  }

  subscribeToSymbol(symbol: string): Observable<MarketTick> {
    return this.marketData$.pipe(
      filter(tick => tick.symbol === symbol)
    );
  }

  ngOnDestroy(): void {
    this.subscriptions.forEach(sub => sub.unsubscribe());
    this.client.deactivate();
  }
}
