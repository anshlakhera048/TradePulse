import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { BehaviorSubject, Observable, interval, switchMap, tap } from 'rxjs';
import { environment } from '@env/environment';
import { PositionResponse } from '../models/trading.models';

@Injectable({ providedIn: 'root' })
export class PortfolioService {
  private positions$ = new BehaviorSubject<PositionResponse[]>([]);
  private loading$ = new BehaviorSubject<boolean>(false);

  readonly positionList$: Observable<PositionResponse[]> = this.positions$.asObservable();
  readonly isLoading$: Observable<boolean> = this.loading$.asObservable();

  readonly totalPnl$: Observable<number> = this.positions$.pipe(
    switchMap(positions => {
      const total = positions.reduce((sum, p) => sum + p.totalPnl, 0);
      return [total];
    })
  );

  constructor(private http: HttpClient) {
    this.loadPositions();

    // Refresh positions every 2 seconds for real-time PnL
    interval(2000).pipe(
      switchMap(() => this.http.get<PositionResponse[]>(`${environment.apiUrl}/portfolio/positions`))
    ).subscribe(positions => {
      this.positions$.next(positions);
    });
  }

  loadPositions(): void {
    this.loading$.next(true);
    this.http.get<PositionResponse[]>(`${environment.apiUrl}/portfolio/positions`).subscribe({
      next: positions => {
        this.positions$.next(positions);
        this.loading$.next(false);
      },
      error: () => this.loading$.next(false)
    });
  }

  getPosition(symbol: string): Observable<PositionResponse> {
    return this.http.get<PositionResponse>(`${environment.apiUrl}/portfolio/positions/${symbol}`);
  }
}
