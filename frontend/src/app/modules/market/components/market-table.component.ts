import { Component, ChangeDetectionStrategy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Observable } from 'rxjs';
import { MatTableModule } from '@angular/material/table';
import { MatCardModule } from '@angular/material/card';
import { MarketTick } from '@core/models/trading.models';
import { MarketDataService } from '@core/services/market-data.service';

@Component({
  selector: 'app-market-table',
  standalone: true,
  imports: [CommonModule, MatTableModule, MatCardModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <mat-card class="market-card">
      <mat-card-header>
        <mat-card-title>Live Market Data</mat-card-title>
      </mat-card-header>
      <mat-card-content>
        <table mat-table [dataSource]="(tickers$ | async) || []" [trackBy]="trackBySymbol" class="market-table">
          <ng-container matColumnDef="symbol">
            <th mat-header-cell *matHeaderCellDef>Symbol</th>
            <td mat-cell *matCellDef="let tick" class="symbol-cell"
                (click)="selectSymbol(tick.symbol)">
              {{ tick.symbol }}
            </td>
          </ng-container>

          <ng-container matColumnDef="price">
            <th mat-header-cell *matHeaderCellDef>Price</th>
            <td mat-cell *matCellDef="let tick" class="mono">
              {{ tick.price | number:'1.2-2' }}
            </td>
          </ng-container>

          <ng-container matColumnDef="change">
            <th mat-header-cell *matHeaderCellDef>Change %</th>
            <td mat-cell *matCellDef="let tick"
                [class.positive]="tick.changePercent > 0"
                [class.negative]="tick.changePercent < 0"
                class="mono">
              {{ tick.changePercent > 0 ? '+' : '' }}{{ tick.changePercent | number:'1.3-3' }}%
            </td>
          </ng-container>

          <ng-container matColumnDef="volume">
            <th mat-header-cell *matHeaderCellDef>Volume</th>
            <td mat-cell *matCellDef="let tick" class="mono">
              {{ tick.volume | number }}
            </td>
          </ng-container>

          <tr mat-header-row *matHeaderRowDef="displayedColumns"></tr>
          <tr mat-row *matRowDef="let row; columns: displayedColumns;"
              [class.selected]="row.symbol === (selectedSymbol$ | async)"
              (click)="selectSymbol(row.symbol)"></tr>
        </table>
      </mat-card-content>
    </mat-card>
  `,
  styles: [`
    .market-card {
      height: 100%;
      overflow: auto;
    }
    .market-table {
      width: 100%;
    }
    .symbol-cell {
      font-weight: 500;
      cursor: pointer;
      color: #64b5f6;
    }
    tr.selected {
      background-color: rgba(233, 69, 96, 0.1) !important;
    }
    tr:hover {
      background-color: rgba(255, 255, 255, 0.03);
      cursor: pointer;
    }
    .mono {
      font-family: 'Roboto Mono', monospace;
      font-size: 13px;
    }
  `]
})
export class MarketTableComponent {
  displayedColumns = ['symbol', 'price', 'change', 'volume'];
  tickers$: Observable<MarketTick[]>;
  selectedSymbol$: Observable<string>;

  constructor(private marketDataService: MarketDataService) {
    this.tickers$ = this.marketDataService.allTickers$;
    this.selectedSymbol$ = this.marketDataService.symbol$;
  }

  trackBySymbol(index: number, item: MarketTick): string {
    return item.symbol;
  }

  selectSymbol(symbol: string): void {
    this.marketDataService.selectSymbol(symbol);
  }
}
