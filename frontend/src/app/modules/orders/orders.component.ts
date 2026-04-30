import { Component, ChangeDetectionStrategy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { MatCardModule } from '@angular/material/card';
import { MatTableModule } from '@angular/material/table';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatChipsModule } from '@angular/material/chips';
import { OrderFormComponent } from './components/order-form.component';
import { OrderService } from '@core/services/order.service';
import { OrderResponse } from '@core/models/trading.models';
import { Observable } from 'rxjs';

@Component({
  selector: 'app-orders',
  standalone: true,
  imports: [
    CommonModule, MatCardModule, MatTableModule,
    MatButtonModule, MatIconModule, MatChipsModule,
    OrderFormComponent
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="orders-page">
      <div class="orders-layout">
        <div class="form-section">
          <app-order-form></app-order-form>
        </div>
        <div class="history-section">
          <mat-card>
            <mat-card-header>
              <mat-card-title>Order History</mat-card-title>
            </mat-card-header>
            <mat-card-content>
              <table mat-table [dataSource]="(orders$ | async) || []" [trackBy]="trackById" class="orders-table">
                <ng-container matColumnDef="symbol">
                  <th mat-header-cell *matHeaderCellDef>Symbol</th>
                  <td mat-cell *matCellDef="let order">{{ order.symbol }}</td>
                </ng-container>

                <ng-container matColumnDef="side">
                  <th mat-header-cell *matHeaderCellDef>Side</th>
                  <td mat-cell *matCellDef="let order"
                      [class.positive]="order.side === 'BUY'"
                      [class.negative]="order.side === 'SELL'">
                    {{ order.side }}
                  </td>
                </ng-container>

                <ng-container matColumnDef="type">
                  <th mat-header-cell *matHeaderCellDef>Type</th>
                  <td mat-cell *matCellDef="let order">{{ order.type }}</td>
                </ng-container>

                <ng-container matColumnDef="quantity">
                  <th mat-header-cell *matHeaderCellDef>Qty</th>
                  <td mat-cell *matCellDef="let order" class="mono">{{ order.quantity }}</td>
                </ng-container>

                <ng-container matColumnDef="price">
                  <th mat-header-cell *matHeaderCellDef>Price</th>
                  <td mat-cell *matCellDef="let order" class="mono">{{ order.price | number:'1.2-2' }}</td>
                </ng-container>

                <ng-container matColumnDef="filled">
                  <th mat-header-cell *matHeaderCellDef>Filled</th>
                  <td mat-cell *matCellDef="let order" class="mono">
                    {{ order.filledQuantity }}/{{ order.quantity }}
                  </td>
                </ng-container>

                <ng-container matColumnDef="status">
                  <th mat-header-cell *matHeaderCellDef>Status</th>
                  <td mat-cell *matCellDef="let order">
                    <span class="status-badge" [attr.data-status]="order.status">
                      {{ order.status }}
                    </span>
                  </td>
                </ng-container>

                <ng-container matColumnDef="actions">
                  <th mat-header-cell *matHeaderCellDef></th>
                  <td mat-cell *matCellDef="let order">
                    @if (order.status === 'PENDING' || order.status === 'PARTIALLY_FILLED') {
                      <button mat-icon-button color="warn" (click)="cancelOrder(order.id)">
                        <mat-icon>close</mat-icon>
                      </button>
                    }
                  </td>
                </ng-container>

                <tr mat-header-row *matHeaderRowDef="displayedColumns"></tr>
                <tr mat-row *matRowDef="let row; columns: displayedColumns;"></tr>
              </table>
            </mat-card-content>
          </mat-card>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .orders-page { padding: 16px; }
    .orders-layout {
      display: grid;
      grid-template-columns: 350px 1fr;
      gap: 16px;
    }
    .orders-table { width: 100%; }
    .mono { font-family: 'Roboto Mono', monospace; font-size: 13px; }
    .status-badge {
      padding: 2px 8px;
      border-radius: 4px;
      font-size: 11px;
      font-weight: 500;
      text-transform: uppercase;
    }
    [data-status="FILLED"] { background: rgba(0, 200, 83, 0.2); color: #00c853; }
    [data-status="PENDING"] { background: rgba(255, 193, 7, 0.2); color: #ffc107; }
    [data-status="PARTIALLY_FILLED"] { background: rgba(33, 150, 243, 0.2); color: #2196f3; }
    [data-status="CANCELLED"] { background: rgba(158, 158, 158, 0.2); color: #9e9e9e; }
    [data-status="REJECTED"] { background: rgba(255, 23, 68, 0.2); color: #ff1744; }
    @media (max-width: 900px) {
      .orders-layout { grid-template-columns: 1fr; }
    }
  `]
})
export class OrdersComponent {
  displayedColumns = ['symbol', 'side', 'type', 'quantity', 'price', 'filled', 'status', 'actions'];
  orders$: Observable<OrderResponse[]>;

  constructor(private orderService: OrderService) {
    this.orders$ = this.orderService.orderList$;
  }

  trackById(index: number, item: OrderResponse): string {
    return item.id;
  }

  cancelOrder(id: string): void {
    this.orderService.cancelOrder(id).subscribe();
  }
}
