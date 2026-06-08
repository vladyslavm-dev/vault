import {
  AfterViewInit,
  ChangeDetectorRef,
  Component,
  OnDestroy,
  OnInit,
  ViewChild,
  computed,
  effect,
  inject,
  signal,
  untracked,
  viewChildren,
} from '@angular/core';
import { ActivatedRoute, ParamMap, Router, RouterLink } from '@angular/router';
import { MatTableDataSource, MatTableModule } from '@angular/material/table';
import { MatPaginator, MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatSort, MatSortModule, Sort } from '@angular/material/sort';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatButtonModule } from '@angular/material/button';
import { MatDividerModule } from '@angular/material/divider';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom, Subscription } from 'rxjs';

import { ApiService } from '../../../core/services/api.service';
import { CsvColumn } from '../../../core/services/csv-export.service';
import { SoundService } from '../../../core/services/sound.service';
import { ToastService } from '../../../core/services/toast.service';
import { WebSocketService } from '../../../core/services/websocket.service';
import { AuthStore } from '../../../core/store/auth.store';
import { ExportDialogComponent, ExportDialogData } from '../../../shared/components/export-dialog/export-dialog.component';
import { ReasonDialogComponent, ReasonDialogData } from '../../../shared/components/reason-dialog/reason-dialog.component';
import { RegisterAssetDialogComponent } from '../../../shared/components/register-asset-dialog/register-asset-dialog.component';
import { TransferDialogComponent, TransferDialogData } from '../../../shared/components/transfer-dialog/transfer-dialog.component';
import { StatusBadgeComponent } from '../../../shared/components/status-badge/status-badge.component';
import { TableSkeletonComponent } from '../../../shared/components/table-skeleton/table-skeleton.component';
import { CurrencyPipe } from '../../../shared/pipes/currency.pipe';
import { RelativeTimePipe } from '../../../shared/pipes/relative-time.pipe';
import { FocusAnchorDirective } from '../shared/focus-anchor.directive';
import { NotificationFocusStore } from '../shared/notification-focus.store';
import { DISPOSAL_REASON_PRESETS, ISSUE_REASON_PRESETS } from '../../../shared/models/asset-options';

export interface Asset {
  id: string;
  name: string;
  category: string;
  referenceId: string;
  estimatedValue: number | null;
  homeLocation: string;
  displayLocation: string;
  status: string;
  custodianId: string | null;
  custodianActive: boolean | null;
  workspaceId: string;
  createdAt: string;
  updatedAt: string;
}

interface CustodianOption {
  id: string;
  displayName: string;
}

interface AssetListResponse {
  content: Asset[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}

interface PagePositionResponse {
  page: number;
}

@Component({
  selector: 'app-vault-overview',
  standalone: true,
  imports: [
    RouterLink,
    MatTableModule,
    MatPaginatorModule,
    MatSortModule,
    MatFormFieldModule,
    MatSelectModule,
    MatButtonModule,
    MatDividerModule,
    MatIconModule,
    MatMenuModule,
    MatTooltipModule,
    StatusBadgeComponent,
    TableSkeletonComponent,
    CurrencyPipe,
    RelativeTimePipe,
    FocusAnchorDirective,
  ],
  providers: [NotificationFocusStore],
  templateUrl: './vault-overview.component.html',
  styleUrl: './vault-overview.component.scss',
})
export class VaultOverviewComponent implements OnInit, AfterViewInit, OnDestroy {
  @ViewChild(MatPaginator)
  set matPaginator(value: MatPaginator | undefined) {
    this.paginator = value ?? null;
    this.dataSource.paginator = value ?? null;
    if (value) {
      void this.resolveFocusIfNeeded();
    }
  }
  @ViewChild(MatSort) sort!: MatSort;

  private readonly api = inject(ApiService);
  private readonly authStore = inject(AuthStore);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly dialog = inject(MatDialog);
  private readonly sound = inject(SoundService);
  private readonly toast = inject(ToastService);
  private readonly ws = inject(WebSocketService);
  private readonly cdr = inject(ChangeDetectorRef);
  readonly focusStore = inject(NotificationFocusStore);
  readonly anchors = viewChildren(FocusAnchorDirective);

  readonly activeGlowId = computed(() => this.focusStore.activeGlowId());

  readonly loading = signal(false);
  readonly dataSource = new MatTableDataSource<Asset>([]);
  readonly totalItems = signal(0);
  readonly activeCustodians = signal<CustodianOption[]>([]);

  readonly displayedColumns = computed(() => {
    const base = ['name', 'category', 'estimatedValue', 'status', 'displayLocation', 'updatedAt'];
    const role = this.userRole();
    if (role === 'ADMIN' || role === 'AUDITOR') return base;
    return [...base, 'actions'];
  });

  readonly statusOptions = [
    'ALL',
    'ACTIVE',
    'ISSUE_REPORTED',
    'IN_TRANSFER',
    'PENDING_DISPOSAL',
    'DISPOSED',
  ];

  readonly categoryOptions = signal<string[]>([
    'HARDWARE', 'FINANCIAL', 'CREDENTIAL', 'PROTOTYPE', 'EQUIPMENT',
  ]);
  readonly selectedStatus = signal('ALL');
  readonly selectedCategory = signal('ALL');

  readonly userRole = computed(() => this.authStore.user()?.role ?? '');
  readonly currentUserId = computed(() => this.authStore.user()?.id ?? '');

  readonly canTransfer = computed(() => this.userRole() === 'CUSTODIAN');
  readonly canReport = computed(() => this.userRole() === 'CUSTODIAN');
  readonly canRegister = computed(() => this.userRole() === 'VAULT_MANAGER');

  private initialSort: { active: string; direction: 'asc' | 'desc' | '' } = { active: 'updatedAt', direction: 'desc' };
  private focusResolutionToken: string | null = null;
  private resolvingFocus = false;
  private routeSub?: Subscription;
  private paginator: MatPaginator | null = null;

  constructor() {
    effect(() => {
      const count = this.ws.transferEvent();
      if (count > 0) {
        untracked(() => void this.loadAssets());
      }
    });

    effect(() => {
      const pendingId = this.focusStore.pendingId();
      const awaitingAnchor = this.focusStore.awaitingAnchor();
      const loading = this.loading();
      this.anchors();
      this.focusStore.anchorVersion();

      if (!pendingId || !awaitingAnchor || loading) return;
      untracked(() => this.activateFocusFromAnchor(pendingId));
    });
  }

  ngOnInit(): void {
    if (this.userRole() === 'VAULT_MANAGER') {
      void this.loadActiveCustodians();
    }

    this.routeSub = this.route.queryParamMap.subscribe((params) => {
      const needsReload = this.applyRouteParams(params);
      if (needsReload) {
        void this.loadAssets();
      } else {
        void this.resolveFocusIfNeeded();
      }
    });
  }

  ngAfterViewInit(): void {
    if (this.sort) {
      this.sort.active = this.initialSort.active;
      this.sort.direction = this.initialSort.direction;
      this.dataSource.sort = this.sort;
      this.cdr.detectChanges();
    }
    void this.resolveFocusIfNeeded();
  }

  ngOnDestroy(): void {
    this.routeSub?.unsubscribe();
    this.focusStore.dispose();
  }

  onStatusFilter(status: string): void {
    this.selectedStatus.set(status);
    this.updateQueryParams();
    void this.loadAssets();
  }

  onCategoryFilter(category: string): void {
    this.selectedCategory.set(category);
    this.updateQueryParams();
    void this.loadAssets();
  }

  onSortChange(sort: Sort): void {
    void sort;
    this.updateQueryParams();
    void this.loadAssets();
  }

  onPageChange(event: PageEvent): void {
    void event;
    void this.loadAssets();
  }

  isTruncated(element: HTMLElement | null): boolean {
    if (!element) return false;
    return element.scrollWidth > element.clientWidth;
  }

  async openExportDialog(): Promise<void> {
    const columns: CsvColumn[] = [
      { key: 'name', label: 'Name' },
      { key: 'category', label: 'Category' },
      { key: 'estimatedValue', label: 'Estimated Value' },
      { key: 'status', label: 'Status' },
      { key: 'displayLocation', label: 'Location' },
    ];

    const params: Record<string, string | number> = { page: 0, size: 10000 };
    if (this.selectedStatus() !== 'ALL') params['status'] = this.selectedStatus();
    if (this.selectedCategory() !== 'ALL') params['category'] = this.selectedCategory();

    const result = await firstValueFrom(this.api.get<AssetListResponse>('/assets', params));

    const today = new Date().toISOString().slice(0, 10);
    this.dialog.open(ExportDialogComponent, {
      width: '480px',
      data: {
        title: 'Export Vault Overview',
        filename: `vault-overview-${today}.csv`,
        columns,
        data: result.content,
      } satisfies ExportDialogData,
    });
  }

  openRegisterDialog(): void {
    const dialogRef = this.dialog.open(RegisterAssetDialogComponent, {
      width: '520px',
      disableClose: true,
    });
    dialogRef.afterClosed().subscribe((created: boolean) => {
      if (created) {
        void this.loadAssets();
      }
    });
  }

  async onTransfer(asset: Asset): Promise<void> {
    const dialogRef = this.dialog.open(TransferDialogComponent, {
      width: '440px',
      data: { asset } satisfies TransferDialogData,
    });

    const transferred = await firstValueFrom(dialogRef.afterClosed());
    if (transferred) {
      this.sound.playTransferSound();
      this.toast.success(`Transfer initiated for ${asset.name}`);
      await this.loadAssets();
    }
  }

  async onReportIssue(asset: Asset): Promise<void> {
    const dialogRef = this.dialog.open(ReasonDialogComponent, {
      width: '440px',
      data: {
        title: `Report Issue: ${asset.name}`,
        presets: [...ISSUE_REASON_PRESETS],
        confirmLabel: 'Report Issue',
        confirmColor: 'warn',
      } satisfies ReasonDialogData,
    });

    const reason = await firstValueFrom(dialogRef.afterClosed());
    if (!reason) return;

    await firstValueFrom(this.api.put(`/assets/${asset.id}/report`, { reason }));
    this.toast.success(`Issue reported for ${asset.name}`);
    await this.loadAssets();
  }

  async onRequestDisposal(asset: Asset): Promise<void> {
    const dialogRef = this.dialog.open(ReasonDialogComponent, {
      width: '440px',
      data: {
        title: `Request Disposal: ${asset.name}`,
        presets: [...DISPOSAL_REASON_PRESETS],
        confirmLabel: 'Request Disposal',
        confirmColor: 'warn',
      } satisfies ReasonDialogData,
    });

    const reason = await firstValueFrom(dialogRef.afterClosed());
    if (!reason) return;

    const endpoint = asset.custodianId == null
      ? `/approvals/assets/${asset.id}/request-disposal`
      : `/approvals/issues/${asset.id}/request-disposal`;

    await firstValueFrom(this.api.post(endpoint, { reason }));
    this.toast.success('Disposal request submitted for approval');
    await this.loadAssets();
  }

  canAssignUnassigned(row: Asset): boolean {
    return this.userRole() === 'VAULT_MANAGER'
      && row.status === 'ACTIVE'
      && row.custodianId == null
      && this.activeCustodians().length > 0;
  }

  canRequestDirectDisposal(row: Asset): boolean {
    return this.userRole() === 'VAULT_MANAGER'
      && row.status === 'ACTIVE'
      && row.custodianId == null;
  }

  canRecoverInactiveCustodian(row: Asset): boolean {
    return this.userRole() === 'VAULT_MANAGER'
      && row.status === 'ACTIVE'
      && row.custodianId != null
      && row.custodianActive === false;
  }

  async assignToCustodian(asset: Asset, custodian: CustodianOption): Promise<void> {
    await firstValueFrom(this.api.put(`/assets/${asset.id}/assignment`, { custodianId: custodian.id }));
    const verb = asset.custodianId == null ? 'assigned' : 'reassigned';
    this.toast.success(`${asset.name} ${verb} to ${custodian.displayName}`);
    await this.loadAssets();
  }

  async unassignToVault(asset: Asset): Promise<void> {
    await firstValueFrom(this.api.put(`/assets/${asset.id}/assignment`, { custodianId: null }));
    this.toast.success(`${asset.name} unassigned to Vault`);
    await this.loadAssets();
  }

  formatStatusOption(status: string): string {
    if (status === 'ALL') return 'All';
    if (status === 'ISSUE_REPORTED') return 'Reported';
    return status
      .toLowerCase()
      .split('_')
      .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
      .join(' ');
  }

  private async loadAssets(options?: { skipFocus?: boolean }): Promise<void> {
    const skipFocus = options?.skipFocus ?? false;
    this.loading.set(true);

    try {
      const params: Record<string, string | number> = {
        page: this.paginator?.pageIndex ?? 0,
        size: this.paginator?.pageSize ?? 25,
      };

      const sortActive = this.sort?.active || this.initialSort.active;
      const sortDir = this.sort?.direction || this.initialSort.direction;
      if (sortActive && sortDir) {
        params['sort'] = `${sortActive},${sortDir}`;
      }

      if (this.selectedStatus() !== 'ALL') {
        params['status'] = this.selectedStatus();
      }

      if (this.selectedCategory() !== 'ALL') {
        params['category'] = this.selectedCategory();
      }

      const result = await firstValueFrom(this.api.get<AssetListResponse>('/assets', params));

      this.dataSource.data = result.content;
      this.totalItems.set(result.totalElements);
    } finally {
      this.loading.set(false);
      if (!skipFocus) {
        await this.resolveFocusIfNeeded();
      }
    }
  }

  private async loadActiveCustodians(): Promise<void> {
    const custodians = await firstValueFrom(this.api.get<CustodianOption[]>('/transfers/custodians'));
    this.activeCustodians.set(custodians);
  }

  private applyRouteParams(params: ParamMap): boolean {
    const status = this.validStatus(params.get('status'));
    const category = this.validCategory(params.get('category'));
    const sortBy = params.get('sortBy') ?? 'updatedAt';
    const sortDirRaw = params.get('sortDir');
    const sortDir: 'asc' | 'desc' = sortDirRaw === 'asc' ? 'asc' : 'desc';

    const nextFocus = params.get('focus');
    const nextFocusTick = params.get('focusTick');

    const statusChanged = this.selectedStatus() !== status;
    const categoryChanged = this.selectedCategory() !== category;
    const sortChanged = this.initialSort.active !== sortBy || this.initialSort.direction !== sortDir;
    const focusChanged = this.focusStore.pendingId() !== nextFocus || this.focusStore.pendingTick() !== nextFocusTick;

    this.selectedStatus.set(status);
    this.selectedCategory.set(category);
    this.initialSort = { active: sortBy, direction: sortDir };
    this.focusStore.setIntent({ id: nextFocus, tick: nextFocusTick, target: 'ASSET' });

    if (focusChanged) {
      this.focusResolutionToken = null;
    }

    if (this.sort) {
      this.sort.active = sortBy;
      this.sort.direction = sortDir;
      this.cdr.detectChanges();
    }

    return statusChanged || categoryChanged || sortChanged || this.dataSource.data.length === 0;
  }

  private async resolveFocusIfNeeded(): Promise<void> {
    if (this.loading() || !this.paginator || this.resolvingFocus) return;

    const pendingId = this.focusStore.pendingId();
    if (!pendingId) return;

    const sortBy = this.sort?.active || this.initialSort.active || 'updatedAt';
    const sortDir = (this.sort?.direction || this.initialSort.direction || 'desc') as 'asc' | 'desc';
    const token = [
      pendingId,
      this.focusStore.pendingTick() ?? '',
      this.selectedStatus(),
      this.selectedCategory(),
      sortBy,
      sortDir,
      this.paginator.pageSize || 25,
    ].join('|');

    if (this.focusResolutionToken === token) return;

    this.focusResolutionToken = token;
    this.resolvingFocus = true;
    this.focusStore.beginResolve();

    try {
      const existsInCurrentPage = this.dataSource.data.some((row) => row.id === pendingId);
      if (existsInCurrentPage) {
        this.focusStore.setResolvedPage(this.paginator.pageIndex);
        this.activateFocusFromAnchor(pendingId);
        return;
      }

      const page = await this.findFocusedAssetPage(pendingId, sortBy, sortDir, this.paginator.pageSize || 25);
      if (page === null) {
        const existsInData = this.dataSource.data.some((row) => row.id === pendingId);
        if (existsInData) {
          this.focusStore.setResolvedPage(this.paginator.pageIndex);
          this.activateFocusFromAnchor(pendingId);
          return;
        }

        this.focusStore.markMiss('asset-page-position-missing');
        await this.clearFocusQueryParams();
        return;
      }

      if (this.paginator.pageIndex !== page) {
        this.paginator.pageIndex = page;
        this.cdr.detectChanges();
        await this.loadAssets({ skipFocus: true });
      }

      const existsInData = this.dataSource.data.some((row) => row.id === pendingId);
      if (!existsInData) {
        this.focusStore.markMiss('asset-target-missing');
        await this.clearFocusQueryParams();
        return;
      }

      this.focusStore.setResolvedPage(page);
      this.activateFocusFromAnchor(pendingId);
    } catch {
      this.focusStore.markMiss('asset-page-position-error');
      await this.clearFocusQueryParams();
    } finally {
      this.resolvingFocus = false;
    }
  }

  private async findFocusedAssetPage(
    assetId: string,
    sortBy: string,
    sortDir: 'asc' | 'desc',
    size: number,
  ): Promise<number | null> {
    try {
      const params: Record<string, string | number> = {
        sortBy,
        sortDir,
        size,
      };

      if (this.selectedStatus() !== 'ALL') {
        params['status'] = this.selectedStatus();
      }
      if (this.selectedCategory() !== 'ALL') {
        params['category'] = this.selectedCategory();
      }

      const { page } = await firstValueFrom(
        this.api.get<PagePositionResponse>(`/assets/${assetId}/page-position`, params),
      );

      return page;
    } catch {
      return null;
    }
  }

  private validStatus(value: string | null): string {
    return value && this.statusOptions.includes(value) ? value : 'ALL';
  }

  private validCategory(value: string | null): string {
    return value && this.categoryOptions().includes(value) ? value : 'ALL';
  }

  private updateQueryParams(): void {
    const queryParams: Record<string, string | null> = {
      status: this.selectedStatus() !== 'ALL' ? this.selectedStatus() : null,
      category: this.selectedCategory() !== 'ALL' ? this.selectedCategory() : null,
      sortBy: this.sort?.active || null,
      sortDir: this.sort?.direction || null,
    };
    this.router.navigate([], { queryParams, replaceUrl: true });
  }

  private async clearFocusQueryParams(): Promise<void> {
    const current = this.route.snapshot.queryParams;
    if (current['focus'] == null && current['focusTick'] == null) return;

    await this.router.navigate([], {
      queryParams: { ...current, focus: null, focusTick: null },
      replaceUrl: true,
    });
  }

  private activateFocusFromAnchor(targetId: string): void {
    if (!this.focusStore.pendingId() || this.focusStore.pendingId() !== targetId) return;
    if (!this.focusStore.awaitingAnchor()) return;

    const anchor = this.focusStore.findAnchor(targetId);
    if (!anchor) return;

    anchor.scrollIntoView({ behavior: 'smooth', block: 'center' });
    this.focusStore.activateGlow(targetId);
    this.focusStore.completeFocus();
    void this.clearFocusQueryParams();
  }
}
