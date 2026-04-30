import { Component, ChangeDetectionStrategy, OnDestroy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { MatCardModule } from '@angular/material/card';
import { NgxEchartsDirective } from 'ngx-echarts';
import { EChartsOption } from 'echarts';
import { BehaviorSubject, Observable, Subject, combineLatest, takeUntil } from 'rxjs';
import { MarketDataService } from '@core/services/market-data.service';
import { MarketTick } from '@core/models/trading.models';

@Component({
  selector: 'app-price-chart',
  standalone: true,
  imports: [CommonModule, MatCardModule, NgxEchartsDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <mat-card class="chart-card">
      <mat-card-header>
        <mat-card-title>{{ (selectedSymbol$ | async) }} Price Chart</mat-card-title>
      </mat-card-header>
      <mat-card-content class="chart-content">
        <div echarts [options]="chartOptions$ | async" [merge]="chartMerge$ | async"
             class="price-chart"></div>
      </mat-card-content>
    </mat-card>
  `,
  styles: [`
    .chart-card {
      height: 100%;
      display: flex;
      flex-direction: column;
    }
    .chart-content {
      flex: 1;
      min-height: 300px;
    }
    .price-chart {
      width: 100%;
      height: 100%;
      min-height: 300px;
    }
  `]
})
export class PriceChartComponent implements OnDestroy {
  private destroy$ = new Subject<void>();
  selectedSymbol$: Observable<string>;
  chartOptions$ = new BehaviorSubject<EChartsOption>(this.getInitialOptions());
  chartMerge$ = new BehaviorSubject<EChartsOption>({});

  private priceData: number[] = [];
  private timeData: string[] = [];
  private readonly MAX_POINTS = 60;

  constructor(private marketDataService: MarketDataService) {
    this.selectedSymbol$ = this.marketDataService.symbol$;

    // Reset chart on symbol change
    this.marketDataService.symbol$.pipe(takeUntil(this.destroy$)).subscribe(() => {
      this.priceData = [];
      this.timeData = [];
      this.chartOptions$.next(this.getInitialOptions());
    });

    // Real-time price updates
    combineLatest([
      this.marketDataService.selectedTickerData$,
      this.marketDataService.symbol$
    ]).pipe(takeUntil(this.destroy$)).subscribe(([tick, symbol]) => {
      if (tick && tick.symbol === symbol) {
        this.updateChart(tick);
      }
    });
  }

  private getInitialOptions(): EChartsOption {
    return {
      backgroundColor: 'transparent',
      grid: {
        left: '10%',
        right: '5%',
        top: '10%',
        bottom: '15%'
      },
      xAxis: {
        type: 'category',
        data: [],
        axisLine: { lineStyle: { color: '#2a2a4a' } },
        axisLabel: { color: '#78909c', fontSize: 10 },
        splitLine: { show: false }
      },
      yAxis: {
        type: 'value',
        scale: true,
        axisLine: { lineStyle: { color: '#2a2a4a' } },
        axisLabel: { color: '#78909c', fontSize: 10 },
        splitLine: { lineStyle: { color: '#2a2a4a', type: 'dashed' } }
      },
      series: [{
        type: 'line',
        data: [],
        smooth: true,
        symbol: 'none',
        lineStyle: { color: '#e94560', width: 2 },
        areaStyle: {
          color: {
            type: 'linear',
            x: 0, y: 0, x2: 0, y2: 1,
            colorStops: [
              { offset: 0, color: 'rgba(233, 69, 96, 0.3)' },
              { offset: 1, color: 'rgba(233, 69, 96, 0.0)' }
            ]
          }
        }
      }],
      tooltip: {
        trigger: 'axis',
        backgroundColor: '#16213e',
        borderColor: '#2a2a4a',
        textStyle: { color: '#e0e0e0' }
      }
    };
  }

  private updateChart(tick: MarketTick): void {
    const time = new Date(tick.timestamp).toLocaleTimeString();

    this.priceData.push(tick.price);
    this.timeData.push(time);

    if (this.priceData.length > this.MAX_POINTS) {
      this.priceData.shift();
      this.timeData.shift();
    }

    // Incremental update via merge
    this.chartMerge$.next({
      xAxis: { data: [...this.timeData] },
      series: [{ data: [...this.priceData] }]
    });
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }
}
