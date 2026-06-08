import { Clipboard } from '@angular/cdk/clipboard';
import { Component, LOCALE_ID, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { formatDate } from '@angular/common';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { firstValueFrom } from 'rxjs';

import { ApiService } from '../../core/services/api.service';
import { AuthStore } from '../../core/store/auth.store';
import { SoundService } from '../../core/services/sound.service';
import { ToastService } from '../../core/services/toast.service';
import { DISPOSAL_REASON_PRESETS } from '../../shared/models/asset-options';
import { ReasonDialogComponent, ReasonDialogData } from '../../shared/components/reason-dialog/reason-dialog.component';
import { StatusBadgeComponent } from '../../shared/components/status-badge/status-badge.component';
import { TooltipIfTruncatedDirective } from '../../shared/components/tooltip-if-truncated.directive';
import { TransferDialogComponent, TransferDialogData } from '../../shared/components/transfer-dialog/transfer-dialog.component';
import { RelativeTimePipe } from '../../shared/pipes/relative-time.pipe';

const estimatedValueFormatter = new Intl.NumberFormat('de-DE', {
  style: 'currency',
  currency: 'EUR',
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});

interface AuditEntry {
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

interface AssetDetail {
  id: string;
  name: string;
  description: string;
  category: string;
  referenceId: string;
  estimatedValue: number | null;
  homeLocation: string;
  displayLocation: string;
  status: string;
  custodianId: string | null;
  custodianName: string | null;
  custodianActive: boolean | null;
  workspaceId: string;
  createdAt: string;
  updatedAt: string;
  recentAuditEntries: AuditEntry[];
}

interface SummaryMetric {
  label: string;
  value: string;
  accent?: boolean;
}

@Component({
  selector: 'app-asset-detail',
  standalone: true,
  imports: [
    RouterLink,
    MatCardModule,
    MatTableModule,
    MatButtonModule,
    MatIconModule,
    MatProgressSpinnerModule,
    MatTooltipModule,
    StatusBadgeComponent,
    TooltipIfTruncatedDirective,
    RelativeTimePipe,
  ],
  templateUrl: './asset-detail.component.html',
  styleUrl: './asset-detail.component.scss',
})
export class AssetDetailComponent implements OnInit {
  private readonly api = inject(ApiService);
  private readonly authStore = inject(AuthStore);
  private readonly route = inject(ActivatedRoute);
  private readonly dialog = inject(MatDialog);
  private readonly clipboard = inject(Clipboard);
  private readonly locale = inject(LOCALE_ID);
  private readonly sound = inject(SoundService);
  private readonly toast = inject(ToastService);

  readonly loading = signal(false);
  readonly asset = signal<AssetDetail | null>(null);

  readonly userRole = computed(() => this.authStore.user()?.role ?? '');
  readonly assetStatus = computed(() => this.asset()?.status ?? '');

  readonly canTransfer = computed(() =>
    this.userRole() === 'CUSTODIAN' &&
    this.assetStatus() === 'ACTIVE',
  );

  readonly canRequestDisposal = computed(() =>
    this.userRole() === 'VAULT_MANAGER' &&
    (
      this.assetStatus() === 'ISSUE_REPORTED'
      || (this.assetStatus() === 'ACTIVE' && this.asset()?.custodianId == null)
    ),
  );
  readonly estimatedValueLabel = computed(() => {
    const estimatedValue = this.asset()?.estimatedValue;
    return estimatedValue == null ? null : this.formatEstimatedValue(estimatedValue);
  });
  readonly summaryMetrics = computed<SummaryMetric[]>(() => {
    const asset = this.asset();
    if (!asset) return [];

    return [
      { label: 'Category', value: asset.category },
      { label: 'Reference ID', value: asset.referenceId, accent: true },
      { label: 'Assigned Location', value: asset.displayLocation },
      { label: 'Home Location', value: asset.homeLocation },
      { label: 'Current Custodian', value: asset.custodianName ?? 'Unassigned' },
      { label: 'Created', value: this.formatDateTime(asset.createdAt) },
    ];
  });

  readonly auditColumns = ['createdAt', 'userName', 'action', 'details', 'hash'];

  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('id');
    if (id) {
      void this.loadAsset(id);
    }
  }

  truncateHash(hash: string): string {
    if (hash.length <= 16) return hash;
    return `${hash.slice(0, 8)}...${hash.slice(-8)}`;
  }

  copyMetric(value: string): void {
    this.clipboard.copy(value);
    this.toast.success('Copied to clipboard');
  }

  async onTransfer(): Promise<void> {
    const asset = this.asset();
    if (!asset) return;

    const dialogRef = this.dialog.open(TransferDialogComponent, {
      width: '440px',
      data: { asset: { id: asset.id, name: asset.name } } satisfies TransferDialogData,
    });

    const transferred = await firstValueFrom(dialogRef.afterClosed());
    if (transferred) {
      this.sound.playTransferSound();
      this.toast.success(`Transfer initiated for ${asset.name}`);
      await this.loadAsset(asset.id);
    }
  }

  async onRequestDisposal(): Promise<void> {
    const asset = this.asset();
    if (!asset) return;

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

    const endpoint = asset.status === 'ACTIVE' && asset.custodianId == null
      ? `/approvals/assets/${asset.id}/request-disposal`
      : `/approvals/issues/${asset.id}/request-disposal`;

    await firstValueFrom(this.api.post(endpoint, { reason }));
    this.toast.success('Disposal request submitted for approval');
    await this.loadAsset(asset.id);
  }

  private async loadAsset(id: string): Promise<void> {
    this.loading.set(true);

    try {
      const result = await firstValueFrom(this.api.get<AssetDetail>(`/assets/${id}`));
      this.asset.set(result);
    } finally {
      this.loading.set(false);
    }
  }

  private formatDateTime(value: string): string {
    return formatDate(value, 'medium', this.locale);
  }

  private formatEstimatedValue(value: number): string {
    return estimatedValueFormatter.format(value);
  }
}
