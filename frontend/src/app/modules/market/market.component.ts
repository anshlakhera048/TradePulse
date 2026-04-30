import { Component, ChangeDetectionStrategy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { MatCardModule } from '@angular/material/card';
import { MarketTableComponent } from './components/market-table.component';
import { PriceChartComponent } from '../../shared/components/price-chart.component';

@Component({
  selector: 'app-market',
  standalone: true,
  imports: [CommonModule, MatCardModule, MarketTableComponent, PriceChartComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="market-page">
      <div class="market-layout">
        <div class="table-section">
          <app-market-table></app-market-table>
        </div>
        <div class="chart-section">
          <app-price-chart></app-price-chart>
        </div>
      </div>
    </div>
  `,
  styles: [`
    .market-page {
      padding: 16px;
    }
    .market-layout {
      display: grid;
      grid-template-columns: 1fr 2fr;
      gap: 16px;
    }
    @media (max-width: 900px) {
      .market-layout {
        grid-template-columns: 1fr;
      }
    }
  `]
})
export class MarketComponent {}
