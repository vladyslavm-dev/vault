import {
  Component,
  inject,
  OnInit,
  OnDestroy,
  computed,
  signal,
} from '@angular/core';
import { Router, RouterOutlet, RouterLink, RouterLinkActive, ChildrenOutletContexts } from '@angular/router';
import { MatSidenavModule } from '@angular/material/sidenav';
import { MatToolbarModule } from '@angular/material/toolbar';
import { MatListModule } from '@angular/material/list';
import { MatIconModule } from '@angular/material/icon';
import { MatButtonModule } from '@angular/material/button';
import { MatTooltipModule } from '@angular/material/tooltip';

import { AuthStore } from '../../core/store/auth.store';
import { ThemeStore } from '../../core/store/theme.store';
import { WebSocketService } from '../../core/services/websocket.service';
import { ApiService } from '../../core/services/api.service';
import { ToastService } from '../../core/services/toast.service';
import { routeAnimation } from '../../shared/animations/route.animations';
import { NotificationBellComponent } from '../../shared/components/notification-bell/notification-bell.component';
import { UserSessionBadgeComponent } from '../../shared/components/user-session-badge/user-session-badge.component';
import { firstValueFrom } from 'rxjs';

interface MenuItem {
  path: string;
  label: string;
  icon: string;
  roles: string[];
}

@Component({
  selector: 'app-dashboard',
  standalone: true,
  imports: [
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    MatSidenavModule,
    MatToolbarModule,
    MatListModule,
    MatIconModule,
    MatButtonModule,
    MatTooltipModule,
    NotificationBellComponent,
    UserSessionBadgeComponent,
  ],
  templateUrl: './dashboard.component.html',
  styleUrl: './dashboard.component.scss',
  animations: [routeAnimation],
})
export class DashboardComponent implements OnInit, OnDestroy {
  private readonly authStore = inject(AuthStore);
  private readonly themeStore = inject(ThemeStore);
  private readonly wsService = inject(WebSocketService);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);
  private readonly contexts = inject(ChildrenOutletContexts);

  readonly sidenavOpen = signal(true);

  readonly user = this.authStore.user;
  readonly themeMode = this.themeStore.mode;
  readonly isDemo = computed(() => !!this.authStore.demoStartedAt());

  private readonly allMenuItems: MenuItem[] = [
    { path: '/dashboard', label: 'Vault Overview', icon: 'inventory_2', roles: ['ADMIN', 'VAULT_MANAGER', 'CUSTODIAN', 'AUDITOR'] },
    { path: '/dashboard/transfers', label: 'Transfer Orders', icon: 'swap_horiz', roles: ['CUSTODIAN'] },
    { path: '/dashboard/approvals', label: 'Approval Queue', icon: 'pending_actions', roles: ['VAULT_MANAGER', 'AUDITOR'] },
    { path: '/dashboard/audit', label: 'Audit Trail', icon: 'history', roles: ['AUDITOR', 'ADMIN'] },
    { path: '/dashboard/admin', label: 'Admin Panel', icon: 'admin_panel_settings', roles: ['ADMIN'] },
  ];

  readonly menuItems = computed(() => {
    const role = this.user()?.role;
    if (!role) return [];
    return this.allMenuItems.filter((item) => item.roles.includes(role));
  });

  getRouteAnimationData(): string {
    return this.contexts.getContext('primary')?.route?.snapshot?.url?.toString() ?? '';
  }

  ngOnInit(): void {
    const user = this.authStore.user();
    if (user) {
      this.wsService.connect(user.workspaceId);
    }
  }

  ngOnDestroy(): void {
    this.wsService.disconnect();
  }

  toggleSidenav(): void {
    this.sidenavOpen.update((v) => !v);
  }

  toggleTheme(): void {
    this.themeStore.toggleTheme();
  }

  async logout(): Promise<void> {
    try {
      await firstValueFrom(this.api.post('/auth/logout', {}));
    } finally {
      // Keep demoWorkspaceId + demoStartedAt so the next role switch reuses the workspace
      this.authStore.clearUser();
      await this.router.navigate(['/']);
      this.toast.info('You have been logged out');
    }
  }
}
