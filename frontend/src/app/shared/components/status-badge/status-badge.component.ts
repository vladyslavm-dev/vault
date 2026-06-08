import { Component, input } from '@angular/core';

const STATUS_TONES: Record<string, string> = {
  ACTIVE: 'active',
  ISSUE_REPORTED: 'reported',
  IN_USE: 'in-use',
  IN_TRANSFER: 'in-transfer',
  PENDING_DISPOSAL: 'pending-disposal',
  DISPOSED: 'disposed',
  TRANSFERRED: 'transferred',
  PENDING: 'pending',
  APPROVED: 'approved',
  REJECTED: 'rejected',
};

const STATUS_LABELS: Record<string, string> = {
  ACTIVE: 'Active',
  ISSUE_REPORTED: 'Reported',
  IN_USE: 'In Use',
  IN_TRANSFER: 'In Transfer',
  PENDING_DISPOSAL: 'Pending Disposal',
  DISPOSED: 'Disposed',
  TRANSFERRED: 'Transferred',
  PENDING: 'Pending',
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
};

@Component({
  selector: 'app-status-badge',
  standalone: true,
  template: `
    <span
      class="status-badge"
      [class.badge-large]="size() === 'large'"
      [attr.data-tone]="getTone()"
      role="status"
    >
      {{ getLabel() }}
    </span>
  `,
  styles: [`
    .status-badge {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      min-height: 30px;
      padding: 0 12px;
      border-radius: 999px;
      font-size: 12px;
      font-weight: 600;
      line-height: 1;
      letter-spacing: 0.01em;
      white-space: nowrap;
      background: var(--status-neutral-bg);
      color: var(--status-neutral-fg);
      border: 1px solid var(--status-neutral-border);
    }

    .status-badge[data-tone='active'] {
      background: var(--status-active-bg);
      color: var(--status-active-fg);
      border-color: var(--status-active-border);
    }

    .status-badge[data-tone='reported'] {
      background: var(--status-reported-bg);
      color: var(--status-reported-fg);
      border-color: var(--status-reported-border);
    }

    .status-badge[data-tone='in-use'] {
      background: var(--status-in-use-bg);
      color: var(--status-in-use-fg);
      border-color: var(--status-in-use-border);
    }

    .status-badge[data-tone='in-transfer'] {
      background: var(--status-in-transfer-bg);
      color: var(--status-in-transfer-fg);
      border-color: var(--status-in-transfer-border);
    }

    .status-badge[data-tone='pending-disposal'] {
      background: var(--status-pending-disposal-bg);
      color: var(--status-pending-disposal-fg);
      border-color: var(--status-pending-disposal-border);
    }

    .status-badge[data-tone='disposed'] {
      background: var(--status-disposed-bg);
      color: var(--status-disposed-fg);
      border-color: var(--status-disposed-border);
    }

    .status-badge[data-tone='transferred'] {
      background: var(--status-transferred-bg);
      color: var(--status-transferred-fg);
      border-color: var(--status-transferred-border);
    }

    .status-badge[data-tone='pending'] {
      background: var(--status-pending-bg);
      color: var(--status-pending-fg);
      border-color: var(--status-pending-border);
    }

    .status-badge[data-tone='approved'] {
      background: var(--status-approved-bg);
      color: var(--status-approved-fg);
      border-color: var(--status-approved-border);
    }

    .status-badge[data-tone='rejected'] {
      background: var(--status-rejected-bg);
      color: var(--status-rejected-fg);
      border-color: var(--status-rejected-border);
    }

    .status-badge.badge-large {
      min-height: 34px;
      padding: 0 14px;
      font-size: 13px;
      font-weight: 600;
      letter-spacing: 0.01em;
    }
  `],
})
export class StatusBadgeComponent {
  readonly status = input.required<string>();
  readonly size = input<'default' | 'large'>('default');

  getTone(): string {
    return STATUS_TONES[this.status()] ?? 'neutral';
  }

  getColor(): string {
    return `var(--status-${this.getTone()}-fg)`;
  }

  getBackground(): string {
    return `var(--status-${this.getTone()}-bg)`;
  }

  getBorder(): string {
    return `1px solid var(--status-${this.getTone()}-border)`;
  }

  getLabel(): string {
    const status = this.status();
    return STATUS_LABELS[status] ?? status.replaceAll('_', ' ');
  }
}
