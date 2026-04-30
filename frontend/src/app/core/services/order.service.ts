import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { BehaviorSubject, Observable, switchMap, tap, timer } from 'rxjs';
import { environment } from '@env/environment';
import { OrderRequest, OrderResponse } from '../models/trading.models';
import { WebSocketService } from './websocket.service';

@Injectable({ providedIn: 'root' })
export class OrderService {
  private orders$ = new BehaviorSubject<OrderResponse[]>([]);
  private loading$ = new BehaviorSubject<boolean>(false);

  readonly orderList$: Observable<OrderResponse[]> = this.orders$.asObservable();
  readonly isLoading$: Observable<boolean> = this.loading$.asObservable();

  constructor(
    private http: HttpClient,
    private wsService: WebSocketService
  ) {
    // Listen for real-time order updates
    this.wsService.orderUpdates$.subscribe(updatedOrder => {
      const current = this.orders$.value;
      const index = current.findIndex(o => o.id === updatedOrder.id);
      if (index >= 0) {
        const updated = [...current];
        updated[index] = updatedOrder;
        this.orders$.next(updated);
      } else {
        this.orders$.next([updatedOrder, ...current]);
      }
    });

    // Initial load
    this.loadOrders();
  }

  placeOrder(request: OrderRequest): Observable<OrderResponse> {
    return this.http.post<OrderResponse>(`${environment.apiUrl}/orders`, request).pipe(
      tap(order => {
        const current = this.orders$.value;
        this.orders$.next([order, ...current]);
      })
    );
  }

  loadOrders(): void {
    this.loading$.next(true);
    this.http.get<OrderResponse[]>(`${environment.apiUrl}/orders`).subscribe({
      next: orders => {
        this.orders$.next(orders);
        this.loading$.next(false);
      },
      error: () => this.loading$.next(false)
    });
  }

  cancelOrder(id: string): Observable<OrderResponse> {
    return this.http.delete<OrderResponse>(`${environment.apiUrl}/orders/${id}`).pipe(
      tap(cancelled => {
        const current = this.orders$.value;
        const index = current.findIndex(o => o.id === id);
        if (index >= 0) {
          const updated = [...current];
          updated[index] = cancelled;
          this.orders$.next(updated);
        }
      })
    );
  }
}
