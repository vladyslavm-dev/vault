import { Component, inject, signal, computed } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatIconModule } from '@angular/material/icon';
import { MatDividerModule } from '@angular/material/divider';

import { ApiService } from '../../core/services/api.service';
import { ToastService } from '../../core/services/toast.service';
import { AuthStore, AuthUser } from '../../core/store/auth.store';
import { firstValueFrom } from 'rxjs';

type DemoRole = 'ADMIN' | 'VAULT_MANAGER' | 'CUSTODIAN' | 'AUDITOR';

interface DemoEntry {
  key: string;
  role: DemoRole;
  label: string;
  icon: string;
  custodianIndex?: 1 | 2;
}

@Component({
  selector: 'app-landing',
  standalone: true,
  imports: [
    RouterLink,
    MatCardModule,
    MatButtonModule,
    MatProgressSpinnerModule,
    MatIconModule,
    MatDividerModule,
  ],
  templateUrl: './landing.component.html',
  styleUrl: './landing.component.scss',
})
export class LandingComponent {
  private readonly api = inject(ApiService);
  private readonly toast = inject(ToastService);
  private readonly authStore = inject(AuthStore);
  private readonly router = inject(Router);

  readonly loadingRole = signal<string | null>(null);

  // "Start Fresh Session" visible only when a workspace exists
  readonly hasExistingSession = computed(() => !!this.authStore.demoWorkspaceId());

  readonly demoRoles: DemoEntry[] = [
    { key: 'admin', role: 'ADMIN', label: 'Admin', icon: 'manage_accounts' },
    { key: 'vm', role: 'VAULT_MANAGER', label: 'Vault Manager', icon: 'inventory_2' },
    { key: 'custodian-1', role: 'CUSTODIAN', label: 'Custodian 1', icon: 'business_center', custodianIndex: 1 },
    { key: 'custodian-2', role: 'CUSTODIAN', label: 'Custodian 2', icon: 'business_center', custodianIndex: 2 },
    { key: 'auditor', role: 'AUDITOR', label: 'Auditor', icon: 'check_circle' },
  ];

  async loginAsDemo(entry: DemoEntry): Promise<void> {
    if (this.loadingRole()) return;

    this.loadingRole.set(entry.key);

    try {
      const role = entry.role;
      const workspaceId = this.authStore.demoWorkspaceId();
      const query = new URLSearchParams();
      if (workspaceId) {
        query.set('workspaceId', workspaceId);
      }
      if (entry.role === 'CUSTODIAN' && entry.custodianIndex) {
        query.set('custodianIndex', String(entry.custodianIndex));
      }

      const params = query.toString();
      const endpoint = params ? `/auth/demo/${role}?${params}` : `/auth/demo/${role}`;

      const result = await firstValueFrom(
        this.api.post<AuthUser>(endpoint, {}),
      );
      this.authStore.setUser(result);
      this.authStore.setDemoState(result.workspaceId);

      this.toast.info(`Logged in as ${result.displayName} (${role})`);

      await this.router.navigate(['/dashboard']);
    } finally {
      this.loadingRole.set(null);
    }
  }

  startFreshSession(): void {
    localStorage.removeItem('vault-auth-store');
    window.location.reload();
  }
}
