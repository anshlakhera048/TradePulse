import { Component, ChangeDetectionStrategy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { OrderService } from '@core/services/order.service';
import { MarketDataService } from '@core/services/market-data.service';
import { Observable } from 'rxjs';

@Component({
  selector: 'app-order-form',
  standalone: true,
  imports: [
    CommonModule, ReactiveFormsModule, MatCardModule,
    MatFormFieldModule, MatInputModule, MatSelectModule,
    MatButtonModule, MatButtonToggleModule, MatSnackBarModule
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <mat-card class="order-form-card">
      <mat-card-header>
        <mat-card-title>Place Order</mat-card-title>
      </mat-card-header>
      <mat-card-content>
        <form [formGroup]="orderForm" (ngSubmit)="submitOrder()">
          <div class="side-toggle">
            <mat-button-toggle-group formControlName="side" class="full-width">
              <mat-button-toggle value="BUY" class="buy-toggle">BUY</mat-button-toggle>
              <mat-button-toggle value="SELL" class="sell-toggle">SELL</mat-button-toggle>
            </mat-button-toggle-group>
          </div>

          <mat-form-field appearance="outline" class="full-width">
            <mat-label>Symbol</mat-label>
            <mat-select formControlName="symbol">
              @for (symbol of symbols; track symbol) {
                <mat-option [value]="symbol">{{ symbol }}</mat-option>
              }
            </mat-select>
          </mat-form-field>

          <mat-form-field appearance="outline" class="full-width">
            <mat-label>Type</mat-label>
            <mat-select formControlName="type">
              <mat-option value="MARKET">Market</mat-option>
              <mat-option value="LIMIT">Limit</mat-option>
            </mat-select>
          </mat-form-field>

          <mat-form-field appearance="outline" class="full-width">
            <mat-label>Quantity</mat-label>
            <input matInput type="number" formControlName="quantity" min="0.0001" step="1">
          </mat-form-field>

          @if (orderForm.get('type')?.value === 'LIMIT') {
            <mat-form-field appearance="outline" class="full-width">
              <mat-label>Price</mat-label>
              <input matInput type="number" formControlName="price" min="0.01" step="0.01">
            </mat-form-field>
          }

          <button mat-raised-button
                  [color]="orderForm.get('side')?.value === 'BUY' ? 'primary' : 'warn'"
                  type="submit"
                  class="full-width submit-btn"
                  [disabled]="orderForm.invalid">
            {{ orderForm.get('side')?.value }} {{ orderForm.get('symbol')?.value }}
          </button>
        </form>
      </mat-card-content>
    </mat-card>
  `,
  styles: [`
    .order-form-card {
      height: 100%;
    }
    form {
      display: flex;
      flex-direction: column;
      gap: 8px;
      padding-top: 8px;
    }
    .side-toggle {
      margin-bottom: 8px;
    }
    .full-width {
      width: 100%;
    }
    .buy-toggle.mat-button-toggle-checked {
      background-color: rgba(0, 200, 83, 0.2) !important;
      color: #00c853 !important;
    }
    .sell-toggle.mat-button-toggle-checked {
      background-color: rgba(255, 23, 68, 0.2) !important;
      color: #ff1744 !important;
    }
    .submit-btn {
      margin-top: 8px;
      height: 48px;
      font-size: 16px;
      font-weight: 500;
    }
  `]
})
export class OrderFormComponent {
  orderForm: FormGroup;
  symbols = ['AAPL', 'TSLA', 'GOOGL', 'MSFT', 'AMZN', 'BTCUSD', 'ETHUSD', 'NVDA', 'META', 'NFLX'];
  selectedSymbol$: Observable<string>;

  constructor(
    private fb: FormBuilder,
    private orderService: OrderService,
    private marketDataService: MarketDataService,
    private snackBar: MatSnackBar
  ) {
    this.selectedSymbol$ = this.marketDataService.symbol$;

    this.orderForm = this.fb.group({
      symbol: [this.marketDataService.getSelectedSymbol(), Validators.required],
      side: ['BUY', Validators.required],
      type: ['MARKET', Validators.required],
      quantity: [1, [Validators.required, Validators.min(0.0001)]],
      price: [null]
    });

    // Sync selected symbol
    this.selectedSymbol$.subscribe(symbol => {
      this.orderForm.patchValue({ symbol });
    });

    // Add price validator for limit orders
    this.orderForm.get('type')?.valueChanges.subscribe(type => {
      const priceControl = this.orderForm.get('price');
      if (type === 'LIMIT') {
        priceControl?.setValidators([Validators.required, Validators.min(0.01)]);
        // Set current price as default
        const currentPrice = this.marketDataService.getCurrentPrice(this.orderForm.get('symbol')?.value);
        if (currentPrice) {
          priceControl?.setValue(currentPrice);
        }
      } else {
        priceControl?.clearValidators();
        priceControl?.setValue(null);
      }
      priceControl?.updateValueAndValidity();
    });
  }

  submitOrder(): void {
    if (this.orderForm.invalid) return;

    const formValue = this.orderForm.value;
    const request = {
      symbol: formValue.symbol,
      side: formValue.side,
      type: formValue.type,
      quantity: formValue.quantity,
      price: formValue.type === 'LIMIT' ? formValue.price : undefined
    };

    this.orderService.placeOrder(request).subscribe({
      next: (order) => {
        this.snackBar.open(
          `Order ${order.status}: ${order.side} ${order.quantity} ${order.symbol}`,
          'Close',
          { duration: 3000, panelClass: order.status === 'FILLED' ? 'success-snack' : 'info-snack' }
        );
      },
      error: (err) => {
        this.snackBar.open(`Order failed: ${err.message}`, 'Close', {
          duration: 5000, panelClass: 'error-snack'
        });
      }
    });
  }
}
