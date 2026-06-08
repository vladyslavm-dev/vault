import {
  ChangeDetectorRef,
  Component,
  inject,
  OnInit,
  AfterViewInit,
  OnDestroy,
  signal,
  ViewChild,
  ElementRef,
  effect,
  untracked,
} from '@angular/core';
import { ActivatedRoute, ParamMap, Router } from '@angular/router';
import { MatTableModule, MatTableDataSource } from '@angular/material/table';
import { MatPaginatorModule, MatPaginator, PageEvent } from '@angular/material/paginator';
import { MatSortModule, MatSort, Sort } from '@angular/material/sort';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatChipsModule } from '@angular/material/chips';
import { firstValueFrom, Subscription } from 'rxjs';

import { ApiService } from '../../../core/services/api.service';
import { CsvColumn } from '../../../core/services/csv-export.service';
import { ToastService } from '../../../core/services/toast.service';
import { SoundService } from '../../../core/services/sound.service';
import { WebSocketService } from '../../../core/services/websocket.service';
import { ExportDialogComponent, ExportDialogData } from '../../../shared/components/export-dialog/export-dialog.component';
import { HashChainViewerComponent } from '../../../shared/components/hash-chain-viewer/hash-chain-viewer.component';
import { TableSkeletonComponent } from '../../../shared/components/table-skeleton/table-skeleton.component';
import { TooltipIfTruncatedDirective } from '../../../shared/components/tooltip-if-truncated.directive';
import { RelativeTimePipe } from '../../../shared/pipes/relative-time.pipe';

export interface AuditEntry {
  id: string;
  assetId: string;
  action: string;
  details: string;
  userId: string;
  userName: string;
  previousHash: string;
  hash: string;
  valid: boolean;
  workspaceId: string;
  createdAt: string;
}

interface AuditListResponse {
  content: AuditEntry[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}

interface IntegrityResult {
  valid: boolean;
  totalEntries: number;
  brokenLinks: number;
  brokenEntryIds: string[];
}

@Component({
  selector: 'app-audit-trail',
  standalone: true,
  imports: [
    MatTableModule,
    MatPaginatorModule,
    MatSortModule,
    MatFormFieldModule,
    MatInputModule,
    MatButtonModule,
    MatIconModule,
    MatProgressSpinnerModule,
    MatTooltipModule,
    MatChipsModule,
    HashChainViewerComponent,
    TableSkeletonComponent,
    TooltipIfTruncatedDirective,
    RelativeTimePipe,
  ],
  templateUrl: './audit-trail.component.html',
  styleUrl: './audit-trail.component.scss',
})
export class AuditTrailComponent implements OnInit, AfterViewInit, OnDestroy {
  private static readonly GUIDED_MOVE_MS = 1100;
  private static readonly GUIDED_HOVER_MS = 550;
  private static readonly GUIDED_PRESS_MS = 180;
  private static readonly GUIDED_CLEANUP_MS = 420;

  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;
  @ViewChild('verifyIntegrityButton')
  verifyIntegrityButton?: ElementRef<HTMLButtonElement>;
  @ViewChild('verifyCtaLink')
  verifyCtaLink?: ElementRef<HTMLElement>;

  private readonly api = inject(ApiService);
  private readonly dialog = inject(MatDialog);
  private readonly toast = inject(ToastService);
  private readonly sound = inject(SoundService);
  private readonly ws = inject(WebSocketService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  private readonly el = inject(ElementRef);
  private readonly cdr = inject(ChangeDetectorRef);

  readonly loading = signal(false);
  readonly verifying = signal(false);
  readonly showChainViewer = signal(false);
  readonly integrityResult = signal<IntegrityResult | null>(null);
  readonly brokenEntryIds = signal<Set<string>>(new Set());
  readonly focusedEntryId = signal<string | null>(null);
  readonly guidedCursorVisible = signal(false);
  readonly guidedCursorX = signal(0);
  readonly guidedCursorY = signal(0);

  readonly dataSource = new MatTableDataSource<AuditEntry>([]);
  readonly totalItems = signal(0);
  readonly assetFilter = signal('');

  readonly displayedColumns = [
    'createdAt',
    'userName',
    'action',
    'details',
    'hash',
  ];

  private initialSort: { active: string; direction: 'asc' | 'desc' | '' } = { active: '', direction: '' };
  private guidedClickRunning = false;
  private routeSub?: Subscription;
  private deepLinkInProgress = false;

  constructor() {
    effect(() => {
      const count = this.ws.auditEvent();
      if (count > 0) untracked(() => this.loadEntries());
    });
  }

  ngOnInit(): void {
    this.routeSub = this.route.queryParamMap.subscribe((params) => {
      this.readQueryParams(params);
      void this.loadEntries().then(() => this.handleDeepLinkParams(params));
    });
  }

  ngAfterViewInit(): void {
    if (this.sort && this.initialSort.active && this.initialSort.direction) {
      this.sort.active = this.initialSort.active;
      this.sort.direction = this.initialSort.direction;
      this.cdr.detectChanges();
    }
  }

  ngOnDestroy(): void {
    this.routeSub?.unsubscribe();
  }

  onAssetFilterChange(value: string): void {
    this.assetFilter.set(value);
    this.updateQueryParams();
    this.loadEntries();
  }

  onSortChange(sortState: Sort): void {
    void sortState;
    this.updateQueryParams();
    this.loadEntries();
  }

  onPageChange(event: PageEvent): void {
    void event;
    this.loadEntries();
  }

  toggleChainViewer(): void {
    this.showChainViewer.update((v) => !v);
  }

  truncateHash(hash: string): string {
    if (hash.length <= 16) return hash;
    return `${hash.slice(0, 8)}...${hash.slice(-8)}`;
  }

  async verifyIntegrity(autoRevealBrokenEntry = true): Promise<void> {
    this.verifying.set(true);

    try {
      const result = await this.runIntegrityCheck();
      this.applyIntegrityResult(result);

      if (autoRevealBrokenEntry && !result.valid && result.brokenEntryIds.length > 0) {
        await this.scrollToBrokenEntry();
      }
    } finally {
      this.verifying.set(false);
    }
  }

  onVerifyIntegrityCtaClick(event?: Event): void {
    void this.runGuidedVerifyClick(event);
  }

  private isElementInViewport(el: HTMLElement): boolean {
    const rect = el.getBoundingClientRect();
    return rect.top >= 0
      && rect.left >= 0
      && rect.bottom <= window.innerHeight
      && rect.right <= window.innerWidth;
  }

  private dispatchPressEvents(
    button: HTMLButtonElement,
    clientX: number,
    clientY: number,
  ): void {
    if (typeof PointerEvent !== 'undefined') {
      button.dispatchEvent(new PointerEvent('pointerdown', {
        bubbles: true,
        clientX,
        clientY,
        pointerId: 1,
        pointerType: 'mouse',
      }));
      button.dispatchEvent(new PointerEvent('pointerup', {
        bubbles: true,
        clientX,
        clientY,
        pointerId: 1,
        pointerType: 'mouse',
      }));
      return;
    }

    button.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, clientX, clientY }));
    button.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, clientX, clientY }));
  }

  private async runGuidedVerifyClick(event?: Event): Promise<void> {
    const button = this.getVerifyIntegrityButton();
    if (!button || this.guidedClickRunning) return;

    if (this.verifying() || button.disabled) {
      button.focus({ preventScroll: true });
      return;
    }

    this.guidedClickRunning = true;
    button.classList.remove('verify-demo-hover', 'verify-demo-press');

    try {
      if (!this.isElementInViewport(button)) {
        button.scrollIntoView?.({ behavior: 'smooth', block: 'center' });
        await this.nextFrame();
        await this.wait(220);
      }

      const start = this.resolveStartPoint(event, button);
      this.showGuidedCursor(start.x, start.y);
      await this.nextFrame();

      const target = this.centerPoint(button);
      this.guidedCursorX.set(target.x);
      this.guidedCursorY.set(target.y);
      await this.wait(AuditTrailComponent.GUIDED_MOVE_MS);

      button.classList.add('verify-demo-hover');
      await this.wait(AuditTrailComponent.GUIDED_HOVER_MS);

      button.classList.add('verify-demo-press');
      this.dispatchPressEvents(button, target.x, target.y);
      await this.wait(AuditTrailComponent.GUIDED_PRESS_MS);
      button.classList.remove('verify-demo-press');

      button.click();
      await this.wait(AuditTrailComponent.GUIDED_CLEANUP_MS);
    } finally {
      button.classList.remove('verify-demo-hover', 'verify-demo-press');
      this.hideGuidedCursor();
      this.guidedClickRunning = false;
    }
  }

  private getVerifyIntegrityButton(): HTMLButtonElement | null {
    return this.verifyIntegrityButton?.nativeElement
      ?? (this.el.nativeElement.querySelector('.verify-integrity-button') as HTMLButtonElement | null);
  }

  private resolveStartPoint(
    event: Event | undefined,
    button: HTMLButtonElement,
  ): { x: number; y: number } {
    const eventTarget = event?.target;
    if (eventTarget instanceof Element) {
      return this.centerPoint(eventTarget);
    }

    const cta = this.verifyCtaLink?.nativeElement;
    if (cta) {
      return this.centerPoint(cta);
    }

    return this.centerPoint(button);
  }

  private centerPoint(element: Element): { x: number; y: number } {
    const rect = element.getBoundingClientRect();
    return {
      x: rect.left + rect.width / 2,
      y: rect.top + rect.height / 2,
    };
  }

  private showGuidedCursor(x: number, y: number): void {
    this.guidedCursorX.set(x);
    this.guidedCursorY.set(y);
    this.guidedCursorVisible.set(true);
  }

  private hideGuidedCursor(): void {
    this.guidedCursorVisible.set(false);
  }

  private wait(ms: number): Promise<void> {
    return new Promise((resolve) => setTimeout(resolve, ms));
  }

  private nextFrame(): Promise<void> {
    return new Promise((resolve) => {
      if (typeof requestAnimationFrame === 'function') {
        requestAnimationFrame(() => resolve());
        return;
      }
      setTimeout(resolve, 16);
    });
  }

  async scrollToBrokenEntry(): Promise<void> {
    const ids = this.brokenEntryIds();
    if (ids.size === 0) return;
    const targetId = [...ids][0];
    this.focusedEntryId.set(targetId);
    await this.scrollToEntry(targetId);
  }

  async scrollToEntry(entryId: string): Promise<void> {
    this.focusedEntryId.set(entryId);
    await this.tryScrollToEntry(entryId);
  }

  private async runIntegrityCheck(): Promise<IntegrityResult> {
    return firstValueFrom(
      this.api.get<IntegrityResult>('/audit/verify'),
    );
  }

  private applyIntegrityResult(result: IntegrityResult): void {
    this.integrityResult.set(result);
    this.brokenEntryIds.set(new Set(result.brokenEntryIds));

    if (result.valid) {
      this.toast.success(
        `Integrity verified: ${result.totalEntries} entries intact`,
      );
      return;
    }

    this.sound.playIntegrityAlert();
    this.toast.error(
      `Integrity broken: ${result.brokenLinks} corrupted entries found`,
    );
  }

  private async tryScrollToEntry(entryId: string): Promise<boolean> {
    const row = this.el.nativeElement.querySelector(`[data-entry-id="${entryId}"]`);
    if (row) {
      this.applyGlassFocus(row);
      return true;
    }

    const pageSize = this.paginator?.pageSize ?? 25;
    try {
      const { page } = await firstValueFrom(
        this.api.get<{ page: number }>(`/audit/${entryId}/page-position`, { size: pageSize }),
      );
      await this.ensurePaginatorReady();
      if (!this.paginator) return false;
      this.paginator.pageIndex = page;
      await this.loadEntries();
      await this.wait(100);

      const target = this.el.nativeElement.querySelector(`[data-entry-id="${entryId}"]`);
      if (target) {
        this.applyGlassFocus(target);
        return true;
      }
    } catch {
      // Reference can be stale if the row is no longer present in the active query.
    }

    return false;
  }

  private async ensurePaginatorReady(maxFrames = 12): Promise<void> {
    for (let i = 0; i < maxFrames; i += 1) {
      if (this.paginator) return;
      await this.nextFrame();
    }
  }

  async openExportDialog(): Promise<void> {
    const columns: CsvColumn[] = [
      { key: 'createdAt', label: 'Timestamp' },
      { key: 'userName', label: 'User' },
      { key: 'action', label: 'Action' },
      { key: 'details', label: 'Details' },
      { key: 'hash', label: 'Hash' },
    ];

    const params: Record<string, string | number> = { page: 0, size: 10000 };
    if (this.assetFilter()) params['search'] = this.assetFilter();

    const result = await firstValueFrom(
      this.api.get<AuditListResponse>('/audit', params),
    );

    const today = new Date().toISOString().slice(0, 10);
    this.dialog.open(ExportDialogComponent, {
      width: '480px',
      data: {
        title: 'Export Audit Trail',
        filename: `vault-audit-trail-${today}.csv`,
        columns,
        data: result.content,
      } satisfies ExportDialogData,
    });
  }

  private applyGlassFocus(el: HTMLElement): void {
    el.scrollIntoView({ behavior: 'smooth', block: 'center' });
    el.classList.add('glass-focus');
    setTimeout(() => el.classList.remove('glass-focus'), 3000);
  }

  private async loadEntries(): Promise<void> {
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

      if (this.assetFilter()) {
        params['search'] = this.assetFilter();
      }

      const result = await firstValueFrom(
        this.api.get<AuditListResponse>('/audit', params),
      );

      this.dataSource.data = result.content;
      this.totalItems.set(result.totalElements);
    } finally {
      this.loading.set(false);
    }
  }

  private readQueryParams(params: ParamMap): void {
    const asset = params.get('asset');
    const sortBy = params.get('sortBy');
    const sortDir = params.get('sortDir') as 'asc' | 'desc' | '';
    if (asset) this.assetFilter.set(asset);
    this.initialSort = {
      active: sortBy ?? 'createdAt',
      direction: sortDir || 'desc',
    };
  }

  private updateQueryParams(): void {
    const queryParams: Record<string, string | null> = {
      asset: this.assetFilter() || null,
      sortBy: this.sort?.active || null,
      sortDir: this.sort?.direction || null,
    };
    this.router.navigate([], { queryParams, replaceUrl: true });
  }

  private async handleDeepLinkParams(params: ParamMap): Promise<void> {
    const shouldVerify = params.get('verify') === '1';
    const focusEntry = params.get('focusEntry');

    if (!shouldVerify && !focusEntry) return;
    if (this.deepLinkInProgress) return;

    this.deepLinkInProgress = true;
    try {
      if (focusEntry) {
        this.focusedEntryId.set(focusEntry);
        this.showChainViewer.set(true);
      }

      if (shouldVerify && !this.verifying()) {
        await this.verifyIntegrity(!focusEntry);
      }

      if (focusEntry) {
        await this.tryScrollToEntry(focusEntry);
      }
    } finally {
      this.deepLinkInProgress = false;
      if (shouldVerify || focusEntry) {
        this.router.navigate([], {
          queryParams: { ...this.route.snapshot.queryParams, verify: null, focusEntry: null },
          replaceUrl: true,
        });
      }
    }
  }
}
