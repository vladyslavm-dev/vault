import { Routes } from '@angular/router';
import { authGuard } from './core/guards/auth.guard';
import { roleGuard } from './core/guards/role.guard';

export const routes: Routes = [
  {
    path: '',
    loadComponent: () =>
      import('./features/landing/landing.component').then(
        (m) => m.LandingComponent
      ),
  },
  {
    path: 'login',
    loadComponent: () =>
      import('./features/login/login.component').then(
        (m) => m.LoginComponent
      ),
  },
  {
    path: 'dashboard',
    loadComponent: () =>
      import('./features/dashboard/dashboard.component').then(
        (m) => m.DashboardComponent
      ),
    canActivate: [authGuard],
    children: [
      {
        path: '',
        loadComponent: () =>
          import(
            './features/dashboard/vault-overview/vault-overview.component'
          ).then((m) => m.VaultOverviewComponent),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN', 'VAULT_MANAGER', 'CUSTODIAN', 'AUDITOR'] },
      },
      {
        path: 'approvals',
        loadComponent: () =>
          import(
            './features/dashboard/approval-queue/approval-queue.component'
          ).then((m) => m.ApprovalQueueComponent),
        canActivate: [roleGuard],
        data: { roles: ['VAULT_MANAGER', 'AUDITOR'] },
      },
      {
        path: 'audit',
        loadComponent: () =>
          import(
            './features/dashboard/audit-trail/audit-trail.component'
          ).then((m) => m.AuditTrailComponent),
        canActivate: [roleGuard],
        data: { roles: ['AUDITOR', 'ADMIN'] },
      },
      {
        path: 'transfers',
        loadComponent: () =>
          import(
            './features/dashboard/transfer-orders/transfer-orders.component'
          ).then((m) => m.TransferOrdersComponent),
        canActivate: [roleGuard],
        data: { roles: ['CUSTODIAN'] },
      },
      {
        path: 'admin',
        loadComponent: () =>
          import(
            './features/dashboard/admin-panel/admin-panel.component'
          ).then((m) => m.AdminPanelComponent),
        canActivate: [roleGuard],
        data: { roles: ['ADMIN'] },
      },
    ],
  },
  {
    path: 'asset/:id',
    loadComponent: () =>
      import('./features/asset-detail/asset-detail.component').then(
        (m) => m.AssetDetailComponent
      ),
    canActivate: [authGuard],
  },
  {
    path: 'data-protection',
    loadComponent: () =>
      import('./features/data-protection/data-protection.component').then(
        (m) => m.DataProtectionComponent
      ),
  },
  {
    path: 'impressum',
    loadComponent: () =>
      import('./features/impressum/impressum.component').then(
        (m) => m.ImpressumComponent
      ),
  },
  {
    path: '**',
    redirectTo: '',
  },
];
