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
import { ActivatedRoute, ParamMap, Router } from '@angular/router';
import { MatTableDataSource, MatTableModule } from '@angular/material/table';
import { MatPaginator, MatPaginatorModule } from '@angular/material/paginator';
import { MatSort, MatSortModule, Sort } from '@angular/material/sort';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom, Subscription } from 'rxjs';

import { CsvColumn } from '../../../core/services/csv-export.service';
import { ExportDialogComponent, ExportDialogData } from '../../../shared/components/export-dialog/export-dialog.component';
import { ApiService } from '../../../core/services/api.service';
import { ToastService } from '../../../core/services/toast.service';
import { SoundService } from '../../../core/services/sound.service';
import { WebSocketService } from '../../../core/services/websocket.service';
import { AuthStore } from '../../../core/store/auth.store';
import { TableSkeletonComponent } from '../../../shared/components/table-skeleton/table-skeleton.component';
import { TooltipIfTruncatedDirective } from '../../../shared/components/tooltip-if-truncated.directive';
import { RelativeTimePipe } from '../../../shared/pipes/relative-time.pipe';
import { FocusAnchorDirective } from '../shared/focus-anchor.directive';
import { NotificationFocusStore } from '../shared/notification-focus.store';

export interface Transfer {
  id: string;
  assetId: string;
  assetName: string;
  fromCustodianId: string;
  fromCustodianName: string;
  toCustodianId: string;
  toCustodianName: string;
  status: string;
  notes: string | null;
  createdAt: string;
  resolvedAt: string | null;
}

interface PagePositionResponse {
  page: number;
}

@Component({
  selector: 'app-transfer-orders',
  standalone: true,
  imports: [
    MatTableModule,
    MatPaginatorModule,
    MatSortModule,
    MatFormFieldModule,
    MatSelectModule,
    MatButtonModule,
    MatIconModule,
    MatTooltipModule,
    MatChipsModule,
    TableSkeletonComponent,
    TooltipIfTruncatedDirective,
    RelativeTimePipe,
    FocusAnchorDirective,
  ],
  providers: [NotificationFocusStore],
  templateUrl: './transfer-orders.component.html',
  styleUrl: './transfer-orders.component.scss',
})
export class TransferOrdersComponent implements OnInit, AfterViewInit, OnDestroy {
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
  private readonly toast = inject(ToastService);
  private readonly sound = inject(SoundService);
  private readonly ws = inject(WebSocketService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly authStore = inject(AuthStore);
  private readonly dialog = inject(MatDialog);
  private readonly cdr = inject(ChangeDetectorRef);
  readonly focusStore = inject(NotificationFocusStore);
  readonly anchors = viewChildren(FocusAnchorDirective);

  readonly activeGlowId = computed(() => this.focusStore.activeGlowId());

  readonly loading = signal(false);
  readonly dataSource = new MatTableDataSource<Transfer>([]);
  readonly totalItems = signal(0);
  readonly selectedStatus = signal('PENDING');
  readonly currentUserId = computed(() => this.authStore.user()?.id ?? '');

  readonly displayedColumns = [
    'assetName',
    'direction',
    'counterparty',
    'status',
    'createdAt',
    'actions',
  ];

  readonly statusOptions = ['PENDING', 'APPROVED', 'REJECTED', 'ALL'];

  private initialSort: { active: string; direction: 'asc' | 'desc' | '' } = { active: 'createdAt', direction: 'desc' };
  private focusResolutionToken: string | null = null;
  private resolvingFocus = false;
  private routeSub?: Subscription;
  private paginator: MatPaginator | null = null;

  constructor() {
    effect(() => {
      const count = this.ws.transferEvent();
      if (count > 0) {
        untracked(() => void this.loadTransfers());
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
    this.routeSub = this.route.queryParamMap.subscribe((params) => {
      const needsReload = this.applyRouteParams(params);
      if (needsReload) {
        void this.loadTransfers();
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
    }
    void this.resolveFocusIfNeeded();
  }

  ngOnDestroy(): void {
    this.routeSub?.unsubscribe();
    this.focusStore.dispose();
  }

  isIncoming(transfer: Transfer): boolean {
    return transfer.toCustodianId === this.currentUserId();
  }

  counterpartyName(transfer: Transfer): string {
    return this.isIncoming(transfer) ? transfer.fromCustodianName : transfer.toCustodianName;
  }

  openExportDialog(): void {
    const columns: CsvColumn[] = [
      { key: 'assetName', label: 'Asset' },
      { key: 'status', label: 'Status' },
      { key: 'createdAt', label: 'Date' },
      { key: 'notes', label: 'Notes' },
    ];
    const today = new Date().toISOString().slice(0, 10);
    this.dialog.open(ExportDialogComponent, {
      width: '480px',
      data: {
        title: 'Export Transfer Orders',
        filename: `vault-transfers-${today}.csv`,
        columns,
        data: this.dataSource.data,
      } satisfies ExportDialogData,
    });
  }

  onStatusFilter(status: string): void {
    if (this.selectedStatus() === status) return;
    this.selectedStatus.set(status);
    this.syncUrlParams({ status });
    void this.loadTransfers();
  }

  onSortChange(sortState: Sort): void {
    this.syncUrlParams({ sortBy: sortState.active, sortDir: sortState.direction || null });
    void this.resolveFocusIfNeeded();
  }

  async accept(transfer: Transfer): Promise<void> {
    await firstValueFrom(this.api.put(`/transfers/${transfer.id}/accept`, {}));
    this.sound.playTransferSound();
    this.toast.success(`Transfer accepted: ${transfer.assetName}`);
    await this.loadTransfers();
  }

  async reject(transfer: Transfer): Promise<void> {
    await firstValueFrom(this.api.put(`/transfers/${transfer.id}/reject`, {}));
    this.toast.info(`Transfer rejected: ${transfer.assetName}`);
    await this.loadTransfers();
  }

  private async loadTransfers(options?: { skipFocus?: boolean }): Promise<void> {
    const skipFocus = options?.skipFocus ?? false;
    this.loading.set(true);

    try {
      const result = await firstValueFrom(this.api.get<Transfer[]>('/transfers'));

      const status = this.selectedStatus();
      const data = status === 'ALL' ? result : result.filter((transfer) => transfer.status === status);

      this.dataSource.data = data;
      this.totalItems.set(data.length);
    } finally {
      this.loading.set(false);
      if (!skipFocus) {
        await this.resolveFocusIfNeeded();
      }
    }
  }

  private applyRouteParams(params: ParamMap): boolean {
    const statusRaw = params.get('status');
    const status = this.statusOptions.includes(statusRaw ?? '') ? (statusRaw as string) : 'PENDING';

    const sortActive = params.get('sortBy') ?? 'createdAt';
    const sortDirRaw = params.get('sortDir');
    const sortDirection: 'asc' | 'desc' = sortDirRaw === 'asc' ? 'asc' : 'desc';

    const nextFocus = params.get('focus');
    const nextFocusTick = params.get('focusTick');

    const statusChanged = this.selectedStatus() !== status;
    const sortChanged = this.initialSort.active !== sortActive || this.initialSort.direction !== sortDirection;
    const focusChanged = this.focusStore.pendingId() !== nextFocus || this.focusStore.pendingTick() !== nextFocusTick;

    this.selectedStatus.set(status);
    this.initialSort = { active: sortActive, direction: sortDirection };
    this.focusStore.setIntent({ id: nextFocus, tick: nextFocusTick, target: 'TRANSFER' });

    if (focusChanged) {
      this.focusResolutionToken = null;
    }

    if (this.sort) {
      this.sort.active = sortActive;
      this.sort.direction = sortDirection;
      this.cdr.detectChanges();
    }

    return statusChanged || sortChanged || this.dataSource.data.length === 0;
  }

  private async resolveFocusIfNeeded(): Promise<void> {
    if (this.loading() || !this.paginator || this.resolvingFocus) return;

    const pendingId = this.focusStore.pendingId();
    if (!pendingId) return;

    const sortBy = this.sort?.active || this.initialSort.active || 'createdAt';
    const sortDir = (this.sort?.direction || this.initialSort.direction || 'desc') as 'asc' | 'desc';
    const pageSize = this.paginator.pageSize || 25;

    const token = [
      pendingId,
      this.focusStore.pendingTick() ?? '',
      this.selectedStatus(),
      sortBy,
      sortDir,
      pageSize,
    ].join('|');

    if (this.focusResolutionToken === token) return;

    this.focusResolutionToken = token;
    this.resolvingFocus = true;
    this.focusStore.beginResolve();

    try {
      const page = await this.findFocusedTransferPage(pendingId, sortBy, sortDir, pageSize);
      if (page === null) {
        const existsInData = this.dataSource.data.some((transfer) => transfer.id === pendingId);
        if (existsInData) {
          this.focusStore.setResolvedPage(this.paginator.pageIndex);
          this.activateFocusFromAnchor(pendingId);
          return;
        }

        this.focusStore.markMiss('transfer-page-position-missing');
        await this.clearFocusQueryParams();
        return;
      }

      if (this.paginator.pageIndex !== page) {
        this.paginator.pageIndex = page;
        this.dataSource.paginator = this.paginator;
        this.cdr.detectChanges();
        await this.loadTransfers({ skipFocus: true });
      }

      const existsInData = this.dataSource.data.some((transfer) => transfer.id === pendingId);
      if (!existsInData) {
        this.focusStore.markMiss('transfer-target-missing');
        await this.clearFocusQueryParams();
        return;
      }

      this.focusStore.setResolvedPage(page);
      this.activateFocusFromAnchor(pendingId);
    } catch {
      this.focusStore.markMiss('transfer-page-position-error');
      await this.clearFocusQueryParams();
    } finally {
      this.resolvingFocus = false;
    }
  }

  private async findFocusedTransferPage(
    transferId: string,
    sortBy: string,
    sortDir: 'asc' | 'desc',
    size: number,
  ): Promise<number | null> {
    try {
      const { page } = await firstValueFrom(
        this.api.get<PagePositionResponse>(`/transfers/${transferId}/page-position`, {
          status: this.selectedStatus(),
          sortBy,
          sortDir,
          size,
        }),
      );
      return page;
    } catch {
      return null;
    }
  }

  private syncUrlParams(params: Record<string, string | null>): void {
    this.router.navigate([], {
      queryParams: { ...this.route.snapshot.queryParams, ...params },
      replaceUrl: true,
    });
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
