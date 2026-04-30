import { Component, ChangeDetectionStrategy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { MatCardModule } from '@angular/material/card';
import { MatTableModule } from '@angular/material/table';
import { PortfolioSummaryComponent } from './components/portfolio-summary.component';
import { PortfolioService } from '@core/services/portfolio.service';
import { PositionResponse } from '@core/models/trading.models';
import { Observable } from 'rxjs';

@Component({
  selector: 'app-portfolio',
  standalone: true,
  imports: [CommonModule, MatCardModule, MatTableModule, PortfolioSummaryComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="portfolio-page">
      <app-portfolio-summary></app-portfolio-summary>
    </div>
  `,
  styles: [`
    .portfolio-page {
      padding: 16px;
    }
  `]
})
export class PortfolioComponent {}
