import { Component, ChangeDetectionStrategy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { MatCardModule } from '@angular/material/card';
import { MatGridListModule } from '@angular/material/grid-list';
import { MarketTableComponent } from '../market/components/market-table.component';
import { OrderFormComponent } from '../orders/components/order-form.component';
import { PortfolioSummaryComponent } from '../portfolio/components/portfolio-summary.component';
import { PriceChartComponent } from '../../shared/components/price-chart.component';
import { OrderBookComponent } from '../../shared/components/order-book.component';

@Component({
  selector: 'app-dashboard',
  standalone: true,
  imports: [
    CommonModule, MatCardModule, MatGridListModule,
    MarketTableComponent, OrderFormComponent,
    PortfolioSummaryComponent, PriceChartComponent,
    OrderBookComponent
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="dashboard-container">
      <div class="dashboard-grid">
        <div class="grid-item market-section">
          <app-market-table></app-market-table>
        </div>
        <div class="grid-item chart-section">
          <app-price-chart></app-price-chart>
        </div>
        <div class="grid-item order-section">
          <app-order-form></app-order-form>
        </div>
        <div class="grid-item orderbook-section">
          <app-order-book></app-order-book>
        </div>
        <div class="grid-item portfolio-section">
          <app-portfolio-summary></app-portfolio-summary>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .dashboard-container {
      padding: 16px;
      height: calc(100vh - 56px);
      overflow: auto;
    }

    .dashboard-grid {
      display: grid;
      grid-template-columns: 1fr 1.5fr 1fr;
      grid-template-rows: auto auto;
      gap: 16px;
      grid-template-areas:
        "market chart order"
        "market orderbook portfolio";
    }

    .market-section { grid-area: market; }
    .chart-section { grid-area: chart; }
    .order-section { grid-area: order; }
    .orderbook-section { grid-area: orderbook; }
    .portfolio-section { grid-area: portfolio; }

    .grid-item {
      min-height: 0;
    }

    @media (max-width: 1200px) {
      .dashboard-grid {
        grid-template-columns: 1fr 1fr;
        grid-template-areas:
          "market chart"
          "order orderbook"
          "portfolio portfolio";
      }
    }

    @media (max-width: 768px) {
      .dashboard-grid {
        grid-template-columns: 1fr;
        grid-template-areas:
          "market"
          "chart"
          "order"
          "orderbook"
          "portfolio";
      }
    }
  `]
})
export class DashboardComponent {}
