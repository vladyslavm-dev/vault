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
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { firstValueFrom, Subscription } from 'rxjs';

import { CsvColumn } from '../../../core/services/csv-export.service';
import {
  ExportDialogComponent,
  ExportDialogData,
} from '../../../shared/components/export-dialog/export-dialog.component';
import { ApiService } from '../../../core/services/api.service';
import { ToastService } from '../../../core/services/toast.service';
import { SoundService } from '../../../core/services/sound.service';
import { WebSocketService } from '../../../core/services/websocket.service';
import { AuthStore } from '../../../core/store/auth.store';
import {
  ReasonDialogComponent,
  ReasonDialogData,
} from '../../../shared/components/reason-dialog/reason-dialog.component';
import { StatusBadgeComponent } from '../../../shared/components/status-badge/status-badge.component';
import { TableSkeletonComponent } from '../../../shared/components/table-skeleton/table-skeleton.component';
import { TooltipIfTruncatedDirective } from '../../../shared/components/tooltip-if-truncated.directive';
import { RelativeTimePipe } from '../../../shared/pipes/relative-time.pipe';
import { FocusAnchorDirective } from '../shared/focus-anchor.directive';
import { NotificationFocusStore } from '../shared/notification-focus.store';
import { DISPOSAL_REASON_PRESETS } from '../../../shared/models/asset-options';

export interface Approval {
  id: string;
  assetId: string;
  assetName: string;
  type: string;
  details: string;
  status: string;
  initiatorId: string;
  initiatorName: string;
  approverId: string | null;
  approverName: string | null;
  rejectionReason: string | null;
  workspaceId: string;
  createdAt: string;
  resolvedAt: string | null;
}

interface VmIssue {
  assetId: string;
  assetName: string;
  reason: string;
  reportedEntryId: string | null;
  reportedAction: string | null;
  reportedById: string | null;
  reportedByName: string;
  assetStatus: string;
  reportedAt: string;
}

interface VmSelfAssessment {
  assetId: string;
  assetName: string;
  status: 'PENDING_DISPOSAL';
  lastActionAt: string;
}

type QueueRow = Approval | VmIssue | VmSelfAssessment;
type VmView = 'issues' | 'self-assessments';

type AuditorStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'ALL';
type FilterValue = AuditorStatus;

interface PagePositionResponse {
  page: number;
}

@Component({
  selector: 'app-approval-queue',
  standalone: true,
  imports: [
    RouterLink,
    MatTableModule,
    MatPaginatorModule,
    MatFormFieldModule,
    MatSelectModule,
    MatButtonModule,
    MatIconModule,
    MatTooltipModule,
    StatusBadgeComponent,
    TableSkeletonComponent,
    TooltipIfTruncatedDirective,
    RelativeTimePipe,
    FocusAnchorDirective,
  ],
  providers: [NotificationFocusStore],
  templateUrl: './approval-queue.component.html',
  styleUrl: './approval-queue.component.scss',
})
export class ApprovalQueueComponent implements OnInit, AfterViewInit, OnDestroy {
  @ViewChild(MatPaginator)
  set matPaginator(value: MatPaginator | undefined) {
    this.paginator = value ?? null;
    this.dataSource.paginator = value ?? null;
    if (value) {
      void this.resolveFocusIfNeeded();
    }
  }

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

  readonly currentUserId = computed(() => this.authStore.user()?.id ?? '');
  readonly userRole = computed(() => this.authStore.user()?.role ?? '');
  readonly isVaultManager = computed(() => this.userRole() === 'VAULT_MANAGER');
  readonly isAuditor = computed(() => this.userRole() === 'AUDITOR');

  readonly loading = signal(false);
  readonly dataSource = new MatTableDataSource<QueueRow>([]);
  readonly totalItems = signal(0);

  readonly selectedView = signal<VmView>('issues');
  readonly selectedFilter = signal<FilterValue>('ALL');

  readonly vmViewOptions: { value: VmView; label: string }[] = [
    { value: 'issues', label: 'Reported by Custodians' },
    { value: 'self-assessments', label: 'Pending Disposal' },
  ];

  readonly filterOptions = computed(() => {
    if (this.isVaultManager()) {
      return [] as { value: FilterValue; label: string }[];
    }

    return [
      { value: 'PENDING', label: 'Pending' },
      { value: 'APPROVED', label: 'Approved' },
      { value: 'REJECTED', label: 'Rejected' },
      { value: 'ALL', label: 'All' },
    ] as { value: FilterValue; label: string }[];
  });

  readonly filterLabel = computed(() => 'Status');

  readonly displayedColumns = computed(() => {
    if (this.isVaultManager()) {
      if (this.selectedView() === 'issues') {
        return ['assetName', 'reportedBy', 'reason', 'reportedAt', 'status', 'actions'];
      }
      return ['assetName', 'status', 'lastActionAt', 'actions'];
    }
    return ['assetName', 'type', 'initiatorName', 'createdAt', 'status', 'actions'];
  });

  readonly emptyStateText = computed(() => {
    if (this.isVaultManager()) {
      if (this.selectedView() === 'issues') {
        return 'No custodian reports found';
      }
      return 'No self-assessment items';
    }

    if (this.selectedFilter() === 'PENDING') {
      return 'No pending approvals';
    }
    return 'No approvals found';
  });

  private focusResolutionToken: string | null = null;
  private resolvingFocus = false;
  private routeSub?: Subscription;
  private paginator: MatPaginator | null = null;

  constructor() {
    effect(() => {
      const count = this.ws.approvalEvent();
      if (count > 0) {
        untracked(() => void this.loadRows());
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
        void this.loadRows();
      } else {
        void this.resolveFocusIfNeeded();
      }
    });
  }

  ngAfterViewInit(): void {
    this.cdr.detectChanges();
    void this.resolveFocusIfNeeded();
  }

  ngOnDestroy(): void {
    this.routeSub?.unsubscribe();
    this.focusStore.dispose();
  }

  openExportDialog(): void {
    const columns = this.buildExportColumns();
    const today = new Date().toISOString().slice(0, 10);

    this.dialog.open(ExportDialogComponent, {
      width: '480px',
      data: {
        title: 'Export Approval Queue',
        filename: `vault-approval-queue-${today}.csv`,
        columns,
        data: this.dataSource.data,
      } satisfies ExportDialogData,
    });
  }

  onViewFilter(view: VmView): void {
    if (!this.isVaultManager() || this.selectedView() === view) return;

    this.selectedView.set(view);
    this.syncUrlParams({ view, status: null });
    void this.loadRows();
  }

  onStatusFilter(value: FilterValue): void {
    if (this.isVaultManager()) return;
    if (this.selectedFilter() === value) return;

    this.selectedFilter.set(value);
    this.syncUrlParams({ status: value });
    void this.loadRows();
  }

  onPageChange(event: PageEvent): void {
    void event;
    // MatPaginator handles page slicing client-side via MatTableDataSource.
  }

  async approve(row: Approval): Promise<void> {
    await firstValueFrom(this.api.put(`/approvals/${row.id}/approve`, {}));
    this.sound.playApprovalSound();
    this.toast.success('Approval granted');
    await this.loadRows();
  }

  async reject(row: Approval): Promise<void> {
    const dialogRef = this.dialog.open(ReasonDialogComponent, {
      width: '440px',
      data: {
        title: 'Reject Request',
        presets: [
          'Insufficient documentation',
          'Does not meet disposal criteria',
          'Asset still in use',
          'Regulatory hold',
        ],
        confirmLabel: 'Reject',
        confirmColor: 'warn',
      } satisfies ReasonDialogData,
    });

    const reason = await firstValueFrom(dialogRef.afterClosed());
    if (!reason) return;

    await firstValueFrom(this.api.put(`/approvals/${row.id}/reject`, { reason }));
    this.toast.info('Approval rejected');
    await this.loadRows();
  }

  async requestDisposal(assetId: string, assetName: string): Promise<void> {
    const dialogRef = this.dialog.open(ReasonDialogComponent, {
      width: '440px',
      data: {
        title: `Request Disposal: ${assetName}`,
        presets: [...DISPOSAL_REASON_PRESETS],
        confirmLabel: 'Request Disposal',
        confirmColor: 'warn',
      } satisfies ReasonDialogData,
    });

    const reason = await firstValueFrom(dialogRef.afterClosed());
    if (!reason) return;

    await firstValueFrom(this.api.post(`/approvals/issues/${assetId}/request-disposal`, { reason }));
    this.toast.success('Moved to Pending Disposal (Submitted)');
    await this.loadRows();
  }

  async rejectIssue(row: VmIssue): Promise<void> {
    await firstValueFrom(this.api.put(`/approvals/issues/${row.assetId}/reject`, {}));
    this.toast.info('Issue report rejected');
    await this.loadRows();
  }

  isApprovalRow(row: QueueRow): row is Approval {
    return 'type' in row && 'initiatorName' in row;
  }

  isIssueRow(row: QueueRow): row is VmIssue {
    return 'reportedByName' in row;
  }

  isSelfAssessmentRow(row: QueueRow): row is VmSelfAssessment {
    return 'lastActionAt' in row && !('reportedByName' in row);
  }

  canApproveRow(row: QueueRow): row is Approval {
    return this.isAuditor() && this.isApprovalRow(row) && row.status === 'PENDING' && row.initiatorId !== this.currentUserId();
  }

  canRequestDisposalIssue(row: QueueRow): row is VmIssue {
    return this.isIssueRow(row) && row.assetStatus === 'ISSUE_REPORTED';
  }

  rowFocusId(row: QueueRow): string {
    if (this.isApprovalRow(row)) return row.id;
    return row.assetId;
  }

  displayIssueStatus(row: VmIssue): string {
    return this.formatStatus(row.assetStatus);
  }

  issueReasonTooltip(row: VmIssue): string {
    const parts = [row.reason];
    if (row.reportedAction) {
      parts.push(`Source: ${row.reportedAction}`);
    }
    if (row.reportedEntryId) {
      parts.push(`Entry: ${row.reportedEntryId.slice(0, 8)}`);
    }
    return parts.join('\n');
  }

  formatStatus(status: string): string {
    if (status === 'ISSUE_REPORTED') return 'Reported';
    return status
      .toLowerCase()
      .split('_')
      .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
      .join(' ');
  }

  private async loadRows(options?: { skipFocus?: boolean }): Promise<void> {
    const skipFocus = options?.skipFocus ?? false;
    this.loading.set(true);

    try {
      const rows = this.isVaultManager()
        ? await this.loadVmRows()
        : await this.loadAuditorRows();

      this.dataSource.data = rows;
      this.totalItems.set(rows.length);
    } finally {
      this.loading.set(false);
      if (!skipFocus) {
        await this.resolveFocusIfNeeded();
      }
    }
  }

  private async loadVmRows(): Promise<QueueRow[]> {
    if (this.selectedView() === 'issues') {
      return firstValueFrom(this.api.get<VmIssue[]>('/approvals/issues'));
    }

    return firstValueFrom(this.api.get<VmSelfAssessment[]>('/approvals/self-assessments'));
  }

  private async loadAuditorRows(): Promise<QueueRow[]> {
    const status = this.selectedFilter() as AuditorStatus;
    const endpoint = status === 'PENDING' ? '/approvals/pending' : '/approvals';

    const rows = await firstValueFrom(this.api.get<Approval[]>(endpoint));
    return status === 'ALL' ? rows : rows.filter((row) => row.status === status);
  }

  private applyRouteParams(params: ParamMap): boolean {
    const role = this.userRole();
    const nextFocus = params.get('focus');
    const nextFocusTick = params.get('focusTick');

    if (role === 'VAULT_MANAGER') {
      const nextView = params.get('view') === 'self-assessments' ? 'self-assessments' : 'issues';
      const viewChanged = nextView !== this.selectedView();
      const focusChanged = this.focusStore.pendingId() !== nextFocus || this.focusStore.pendingTick() !== nextFocusTick;

      this.selectedView.set(nextView);
      this.focusStore.setIntent({ id: nextFocus, tick: nextFocusTick, target: 'APPROVAL' });

      if (focusChanged) {
        this.focusResolutionToken = null;
      }

      return viewChanged || this.dataSource.data.length === 0;
    }

    const nextStatus = this.validAuditorStatus(params.get('status'));
    const statusChanged = nextStatus !== this.selectedFilter();
    const focusChanged = this.focusStore.pendingId() !== nextFocus || this.focusStore.pendingTick() !== nextFocusTick;

    this.selectedFilter.set(nextStatus);
    this.focusStore.setIntent({ id: nextFocus, tick: nextFocusTick, target: 'APPROVAL' });

    if (focusChanged) {
      this.focusResolutionToken = null;
    }

    return statusChanged || this.dataSource.data.length === 0;
  }

  private async resolveFocusIfNeeded(): Promise<void> {
    if (this.loading() || !this.paginator || this.resolvingFocus) return;

    const pendingId = this.focusStore.pendingId();
    if (!pendingId) return;

    const token = [
      pendingId,
      this.focusStore.pendingTick() ?? '',
      this.userRole(),
      this.selectedView(),
      this.selectedFilter(),
      this.paginator.pageSize || 25,
    ].join('|');

    if (this.focusResolutionToken === token) return;

    this.focusResolutionToken = token;
    this.resolvingFocus = true;
    this.focusStore.beginResolve();

    try {
      const page = await this.findFocusedRowPage(pendingId, this.paginator.pageSize || 25);
      if (page === null) {
        const existsInData = this.dataSource.data.some((row) => this.rowFocusId(row) === pendingId);
        if (existsInData) {
          this.focusStore.setResolvedPage(this.paginator.pageIndex);
          this.activateFocusFromAnchor(pendingId);
          return;
        }

        this.focusStore.markMiss('approval-page-position-missing');
        await this.clearFocusQueryParams();
        return;
      }

      if (this.paginator.pageIndex !== page) {
        this.paginator.pageIndex = page;
        this.dataSource.paginator = this.paginator;
        this.cdr.detectChanges();
      }

      let existsInData = this.dataSource.data.some((row) => this.rowFocusId(row) === pendingId);
      if (!existsInData) {
        await this.loadRows({ skipFocus: true });
        existsInData = this.dataSource.data.some((row) => this.rowFocusId(row) === pendingId);
      }

      if (!existsInData) {
        this.focusStore.markMiss('approval-target-missing');
        await this.clearFocusQueryParams();
        return;
      }

      this.focusStore.setResolvedPage(page);
      this.activateFocusFromAnchor(pendingId);
    } catch {
      this.focusStore.markMiss('approval-page-position-error');
      await this.clearFocusQueryParams();
    } finally {
      this.resolvingFocus = false;
    }
  }

  private async findFocusedRowPage(targetId: string, pageSize: number): Promise<number | null> {
    try {
      if (this.isVaultManager()) {
        const { page } = await firstValueFrom(
          this.api.get<PagePositionResponse>(`/approvals/assets/${targetId}/page-position`, {
            view: this.selectedView(),
            size: pageSize,
          }),
        );
        return page;
      }

      const { page } = await firstValueFrom(
        this.api.get<PagePositionResponse>(`/approvals/${targetId}/page-position`, {
          status: this.selectedFilter().toString(),
          size: pageSize,
        }),
      );
      return page;
    } catch {
      return null;
    }
  }

  private validAuditorStatus(value: string | null): AuditorStatus {
    if (value === 'APPROVED' || value === 'REJECTED' || value === 'ALL') {
      return value;
    }
    return 'PENDING';
  }

  private buildExportColumns(): CsvColumn[] {
    if (this.isVaultManager()) {
      if (this.selectedView() === 'issues') {
        return [
          { key: 'assetName', label: 'Asset' },
          { key: 'reportedByName', label: 'Reported By' },
          { key: 'reason', label: 'Reason' },
          { key: 'assetStatus', label: 'Asset Status' },
          { key: 'reportedAt', label: 'Reported At' },
        ];
      }
      return [
        { key: 'assetName', label: 'Asset' },
        { key: 'status', label: 'Status' },
        { key: 'lastActionAt', label: 'Last Action' },
      ];
    }

    return [
      { key: 'assetName', label: 'Asset' },
      { key: 'type', label: 'Type' },
      { key: 'initiatorName', label: 'Initiator' },
      { key: 'createdAt', label: 'Created At' },
      { key: 'status', label: 'Status' },
    ];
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
