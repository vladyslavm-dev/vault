import {
  Component,
  inject,
  OnInit,
  signal,
  computed,
  ViewChild,
  AfterViewInit,
} from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { MatTableModule, MatTableDataSource } from '@angular/material/table';
import { MatPaginatorModule, MatPaginator } from '@angular/material/paginator';
import { MatSortModule, MatSort, Sort } from '@angular/material/sort';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatChipsModule } from '@angular/material/chips';
import { MatSelectModule } from '@angular/material/select';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatDialog } from '@angular/material/dialog';
import { DatePipe } from '@angular/common';
import { firstValueFrom } from 'rxjs';

import { CsvColumn } from '../../../core/services/csv-export.service';
import { ExportDialogComponent, ExportDialogData } from '../../../shared/components/export-dialog/export-dialog.component';
import { ApiService } from '../../../core/services/api.service';
import { ToastService } from '../../../core/services/toast.service';
import { AuthStore } from '../../../core/store/auth.store';
import { ConfirmDialogComponent } from '../../../shared/components/confirm-dialog/confirm-dialog.component';
import { CreateUserDialogComponent } from '../../../shared/components/create-user-dialog/create-user-dialog.component';
import { PasswordDialogComponent, PasswordDialogData } from '../../../shared/components/password-dialog/password-dialog.component';
import { TableSkeletonComponent } from '../../../shared/components/table-skeleton/table-skeleton.component';
import { TooltipIfTruncatedDirective } from '../../../shared/components/tooltip-if-truncated.directive';
import { RelativeTimePipe } from '../../../shared/pipes/relative-time.pipe';

export interface ManagedUser {
  id: string;
  displayName: string;
  role: string;
  active: boolean;
  adminLocked: boolean;
  createdAt: string;
  lastLoginAt: string | null;
}

interface ResetPasswordResponse {
  userId: string;
  generatedPassword: string;
}

const ROLE_COLORS: Record<string, string> = {
  ADMIN: '#C62828',
  VAULT_MANAGER: '#6A1B9A',
  CUSTODIAN: '#1565C0',
  AUDITOR: '#2E7D32',
};

@Component({
  selector: 'app-admin-panel',
  standalone: true,
  imports: [
    DatePipe,
    RelativeTimePipe,
    MatTableModule,
    MatPaginatorModule,
    MatSortModule,
    MatButtonModule,
    MatIconModule,
    MatTooltipModule,
    MatChipsModule,
    MatSelectModule,
    MatFormFieldModule,
    TableSkeletonComponent,
    TooltipIfTruncatedDirective,
  ],
  templateUrl: './admin-panel.component.html',
  styleUrl: './admin-panel.component.scss',
})
export class AdminPanelComponent implements OnInit, AfterViewInit {
  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  private readonly api = inject(ApiService);
  private readonly toast = inject(ToastService);
  private readonly dialog = inject(MatDialog);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly authStore = inject(AuthStore);

  readonly currentUserId = computed(() => this.authStore.user()?.id ?? '');

  readonly loading = signal(false);
  readonly dataSource = new MatTableDataSource<ManagedUser>([]);
  readonly totalItems = signal(0);
  readonly roleFilter = signal<string>('ALL');

  readonly displayedColumns = [
    'displayName',
    'role',
    'active',
    'lastLoginAt',
    'createdAt',
    'actions',
  ];

  // URL-synced sort state
  private initialSort: { active: string; direction: 'asc' | 'desc' | '' } = { active: '', direction: '' };

  ngOnInit(): void {
    const params = this.route.snapshot.queryParamMap;
    this.initialSort = {
      active: params.get('sortBy') ?? 'displayName',
      direction: (params.get('sortDir') as 'asc' | 'desc') ?? 'asc',
    };
    this.roleFilter.set(params.get('role') ?? 'ALL');
    this.loadUsers();
  }

  ngAfterViewInit(): void {
    this.sort.active = this.initialSort.active;
    this.sort.direction = this.initialSort.direction;
    this.dataSource.sort = this.sort;
    this.dataSource.paginator = this.paginator;
  }

  onSortChange(sortState: Sort): void {
    this.syncUrlParams({ sortBy: sortState.active, sortDir: sortState.direction || null });
  }

  onRoleFilterChange(role: string): void {
    this.roleFilter.set(role);
    this.syncUrlParams({ role: role === 'ALL' ? null : role });
    this.applyFilter();
  }

  roleColor(role: string): string {
    return ROLE_COLORS[role] ?? '#757575';
  }

  canManageCredentials(user: ManagedUser): boolean {
    return !user.adminLocked;
  }

  canToggleUser(user: ManagedUser): boolean {
    return !user.adminLocked && user.id !== this.currentUserId();
  }

  openExportDialog(): void {
    const columns: CsvColumn[] = [
      { key: 'displayName', label: 'Display Name' },
      { key: 'role', label: 'Role' },
      { key: 'active', label: 'Status' },
      { key: 'lastLoginAt', label: 'Last Login' },
      { key: 'createdAt', label: 'Created' },
    ];
    const today = new Date().toISOString().slice(0, 10);
    this.dialog.open(ExportDialogComponent, {
      width: '480px',
      data: {
        title: 'Export User Management',
        filename: `vault-users-${today}.csv`,
        columns,
        data: this.dataSource.data,
      } satisfies ExportDialogData,
    });
  }

  async openCreateUserDialog(): Promise<void> {
    const dialogRef = this.dialog.open(CreateUserDialogComponent, {
      width: '440px',
      disableClose: true,
    });

    const created = await firstValueFrom(dialogRef.afterClosed());
    if (created) {
      await this.loadUsers();
    }
  }

  async resetPassword(user: ManagedUser): Promise<void> {
    const dialogRef = this.dialog.open(ConfirmDialogComponent, {
      data: {
        title: 'Reset Password',
        message: `Generate a new password for ${user.displayName}? The old password will stop working immediately.`,
        confirmLabel: 'Reset',
        confirmColor: 'warn',
      },
    });

    const confirmed = await firstValueFrom(dialogRef.afterClosed());
    if (!confirmed) return;

    const result = await firstValueFrom(
      this.api.put<ResetPasswordResponse>(`/admin/users/${user.id}/reset-password`, {}),
    );

    this.dialog.open(PasswordDialogComponent, {
      width: '440px',
      data: {
        title: 'Password Reset',
        displayName: user.displayName,
        password: result.generatedPassword,
      } satisfies PasswordDialogData,
    });
  }

  async toggleUserActive(user: ManagedUser): Promise<void> {
    const action = user.active ? 'disable' : 'enable';
    const dialogRef = this.dialog.open(ConfirmDialogComponent, {
      data: {
        title: `${user.active ? 'Disable' : 'Enable'} User`,
        message: `Are you sure you want to ${action} ${user.displayName}?`,
        confirmLabel: user.active ? 'Disable' : 'Enable',
        confirmColor: user.active ? 'warn' : 'primary',
      },
    });

    const confirmed = await firstValueFrom(dialogRef.afterClosed());
    if (!confirmed) return;

    await firstValueFrom(
      this.api.put(`/admin/users/${user.id}/${action}`, {}),
    );

    this.toast.success(`User ${action}d successfully`);
    this.loadUsers();
  }

  private async loadUsers(): Promise<void> {
    this.loading.set(true);

    try {
      const result = await firstValueFrom(
        this.api.get<ManagedUser[]>('/admin/users'),
      );

      this.dataSource.data = result;
      this.totalItems.set(result.length);
      this.applyFilter();
    } finally {
      this.loading.set(false);
    }
  }

  private applyFilter(): void {
    const role = this.roleFilter();
    if (role === 'ALL') {
      this.dataSource.filterPredicate = () => true;
      this.dataSource.filter = '';
    } else {
      this.dataSource.filterPredicate = (data: ManagedUser) => data.role === role;
      this.dataSource.filter = role;
    }
  }

  private syncUrlParams(params: Record<string, string | null>): void {
    const queryParams: Record<string, string | null> = {
      ...this.route.snapshot.queryParams,
      ...params,
    };
    this.router.navigate([], { queryParams, replaceUrl: true });
  }
}
