import { Component, ChangeDetectionStrategy } from '@angular/core';
import { RouterOutlet, RouterLink, RouterLinkActive } from '@angular/router';
import { MatToolbarModule } from '@angular/material/toolbar';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSidenavModule } from '@angular/material/sidenav';
import { MatListModule } from '@angular/material/list';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [
    RouterOutlet, RouterLink, RouterLinkActive,
    MatToolbarModule, MatButtonModule, MatIconModule,
    MatSidenavModule, MatListModule
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <mat-toolbar class="app-toolbar">
      <mat-icon class="logo-icon">show_chart</mat-icon>
      <span class="app-title">TradePulse</span>
      <nav class="nav-links">
        <a mat-button routerLink="/dashboard" routerLinkActive="active">
          <mat-icon>dashboard</mat-icon> Dashboard
        </a>
        <a mat-button routerLink="/market" routerLinkActive="active">
          <mat-icon>trending_up</mat-icon> Market
        </a>
        <a mat-button routerLink="/orders" routerLinkActive="active">
          <mat-icon>receipt_long</mat-icon> Orders
        </a>
        <a mat-button routerLink="/portfolio" routerLinkActive="active">
          <mat-icon>account_balance_wallet</mat-icon> Portfolio
        </a>
      </nav>
      <span class="spacer"></span>
      <div class="status-indicator" [class.connected]="true">
        <mat-icon>wifi</mat-icon>
        <span>Live</span>
      </div>
    </mat-toolbar>
    <main class="main-content">
      <router-outlet></router-outlet>
    </main>
  `,
  styles: [`
    .app-toolbar {
      position: fixed;
      top: 0;
      left: 0;
      right: 0;
      z-index: 1000;
      display: flex;
      align-items: center;
      gap: 8px;
      height: 56px;
    }

    .logo-icon {
      color: #e94560;
      font-size: 28px;
      width: 28px;
      height: 28px;
    }

    .app-title {
      font-weight: 500;
      font-size: 20px;
      margin-right: 24px;
      background: linear-gradient(135deg, #e94560, #ff6b6b);
      -webkit-background-clip: text;
      -webkit-text-fill-color: transparent;
    }

    .nav-links {
      display: flex;
      gap: 4px;

      a {
        color: #90a4ae;
        &.active {
          color: #e94560;
        }
      }
    }

    .spacer {
      flex: 1;
    }

    .status-indicator {
      display: flex;
      align-items: center;
      gap: 4px;
      font-size: 12px;
      color: #78909c;

      &.connected {
        color: #00c853;
      }

      mat-icon {
        font-size: 16px;
        width: 16px;
        height: 16px;
      }
    }

    .main-content {
      margin-top: 56px;
      min-height: calc(100vh - 56px);
    }
  `]
})
export class AppComponent {}
