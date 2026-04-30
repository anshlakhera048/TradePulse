import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: '',
    redirectTo: 'dashboard',
    pathMatch: 'full'
  },
  {
    path: 'dashboard',
    loadComponent: () => import('./modules/dashboard/dashboard.component')
      .then(m => m.DashboardComponent)
  },
  {
    path: 'market',
    loadComponent: () => import('./modules/market/market.component')
      .then(m => m.MarketComponent)
  },
  {
    path: 'orders',
    loadComponent: () => import('./modules/orders/orders.component')
      .then(m => m.OrdersComponent)
  },
  {
    path: 'portfolio',
    loadComponent: () => import('./modules/portfolio/portfolio.component')
      .then(m => m.PortfolioComponent)
  }
];
