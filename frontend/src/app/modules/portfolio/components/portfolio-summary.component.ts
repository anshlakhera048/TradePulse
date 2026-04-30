import { Component, ChangeDetectionStrategy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { MatCardModule } from '@angular/material/card';
import { MatTableModule } from '@angular/material/table';
import { Observable } from 'rxjs';
import { PortfolioService } from '@core/services/portfolio.service';
import { PositionResponse } from '@core/models/trading.models';

@Component({
  selector: 'app-portfolio-summary',
  standalone: true,
  imports: [CommonModule, MatCardModule, MatTableModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <mat-card class="portfolio-card">
      <mat-card-header>
        <mat-card-title>Portfolio & PnL</mat-card-title>
      </mat-card-header>
      <mat-card-content>
        @if ((positions$ | async); as positions) {
          @if (positions.length === 0) {
            <div class="empty-state">
              <p>No positions yet. Place an order to get started.</p>
            </div>
          } @else {
            <div class="total-pnl" [class.positive]="getTotalPnl(positions) > 0"
                 [class.negative]="getTotalPnl(positions) < 0">
              <span class="pnl-label">Total PnL</span>
              <span class="pnl-value mono">{{ getTotalPnl(positions) | number:'1.2-2' }}</span>
            </div>
            <table mat-table [dataSource]="positions" [trackBy]="trackBySymbol" class="portfolio-table">
              <ng-container matColumnDef="symbol">
                <th mat-header-cell *matHeaderCellDef>Symbol</th>
                <td mat-cell *matCellDef="let pos" class="symbol-cell">{{ pos.symbol }}</td>
              </ng-container>

              <ng-container matColumnDef="quantity">
                <th mat-header-cell *matHeaderCellDef>Qty</th>
                <td mat-cell *matCellDef="let pos" class="mono">{{ pos.quantity | number:'1.0-4' }}</td>
              </ng-container>

              <ng-container matColumnDef="avgCost">
                <th mat-header-cell *matHeaderCellDef>Avg Cost</th>
                <td mat-cell *matCellDef="let pos" class="mono">{{ pos.avgCost | number:'1.2-2' }}</td>
              </ng-container>

              <ng-container matColumnDef="currentPrice">
                <th mat-header-cell *matHeaderCellDef>Current</th>
                <td mat-cell *matCellDef="let pos" class="mono">{{ pos.currentPrice | number:'1.2-2' }}</td>
              </ng-container>

              <ng-container matColumnDef="unrealizedPnl">
                <th mat-header-cell *matHeaderCellDef>Unrealized PnL</th>
                <td mat-cell *matCellDef="let pos" class="mono"
                    [class.positive]="pos.unrealizedPnl > 0"
                    [class.negative]="pos.unrealizedPnl < 0">
                  {{ pos.unrealizedPnl | number:'1.2-2' }}
                </td>
              </ng-container>

              <ng-container matColumnDef="totalPnl">
                <th mat-header-cell *matHeaderCellDef>Total PnL</th>
                <td mat-cell *matCellDef="let pos" class="mono"
                    [class.positive]="pos.totalPnl > 0"
                    [class.negative]="pos.totalPnl < 0">
                  {{ pos.totalPnl | number:'1.2-2' }}
                </td>
              </ng-container>

              <tr mat-header-row *matHeaderRowDef="displayedColumns"></tr>
              <tr mat-row *matRowDef="let row; columns: displayedColumns;"></tr>
            </table>
          }
        }
      </mat-card-content>
    </mat-card>
  `,
  styles: [`
    .portfolio-card { height: 100%; overflow: auto; }
    .portfolio-table { width: 100%; }
    .symbol-cell { font-weight: 500; color: #64b5f6; }
    .mono { font-family: 'Roboto Mono', monospace; font-size: 13px; }
    .empty-state {
      text-align: center;
      padding: 24px;
      color: #78909c;
    }
    .total-pnl {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding: 12px 16px;
      margin-bottom: 12px;
      border-radius: 8px;
      background: rgba(255, 255, 255, 0.03);
      border: 1px solid var(--color-border);
    }
    .pnl-label {
      font-size: 14px;
      color: #90a4ae;
    }
    .pnl-value {
      font-size: 20px;
      font-weight: 500;
    }
  `]
})
export class PortfolioSummaryComponent {
  displayedColumns = ['symbol', 'quantity', 'avgCost', 'currentPrice', 'unrealizedPnl', 'totalPnl'];
  positions$: Observable<PositionResponse[]>;

  constructor(private portfolioService: PortfolioService) {
    this.positions$ = this.portfolioService.positionList$;
  }

  trackBySymbol(index: number, item: PositionResponse): string {
    return item.symbol;
  }

  getTotalPnl(positions: PositionResponse[]): number {
    return positions.reduce((sum, p) => sum + p.totalPnl, 0);
  }
}
