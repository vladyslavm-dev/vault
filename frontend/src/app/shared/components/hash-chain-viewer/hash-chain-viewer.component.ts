import { Component, ElementRef, OnDestroy, effect, inject, input, output } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RelativeTimePipe } from '../../pipes/relative-time.pipe';

export interface HashChainEntry {
  id: string;
  hash: string;
  action: string;
  createdAt: string;
}

@Component({
  selector: 'app-hash-chain-viewer',
  standalone: true,
  imports: [MatIconModule, MatTooltipModule, RelativeTimePipe],
  template: `
    <div class="chain-viewer">
      @if (!verified()) {
        <p class="hint">Click <strong>Verify Integrity</strong> to check the hash chain.</p>
      }
      @for (entry of entries(); track entry.id; let i = $index) {
        <div
          class="chain-node"
          [class.invalid]="isBroken(entry.id)"
          [attr.data-entry-id]="entry.id"
          (click)="onEntryClick(entry)"
          (keydown.enter)="onEntryKeydown($event, entry)"
          (keydown.space)="onEntryKeydown($event, entry)"
          tabindex="0"
          role="button"
        >
          <div class="chain-indicator">
            @if (verified()) {
              @if (!isBroken(entry.id)) {
                <mat-icon class="valid-icon">check_circle</mat-icon>
              } @else {
                <mat-icon class="invalid-icon">error</mat-icon>
              }
            } @else {
              <mat-icon class="pending-icon">radio_button_unchecked</mat-icon>
            }
            @if (i < entries().length - 1) {
              <div class="chain-line" [class.broken]="isBroken(entry.id)" [class.pending]="!verified()"></div>
            }
          </div>

          <div class="chain-content">
            <div class="chain-action">{{ entry.action }}</div>
            <code [matTooltip]="entry.hash">{{ truncateHash(entry.hash) }}</code>
            <span class="chain-timestamp">{{ entry.createdAt | relativeTime }}</span>
            @if (isBroken(entry.id)) {
              <span class="integrity-error">INTEGRITY ERROR — hash tampered</span>
            }
          </div>
        </div>
      }
    </div>
  `,
  styles: [`
    .chain-viewer {
      padding: 16px 0;
    }

    .hint {
      color: var(--vault-text-secondary);
      font-size: 13px;
      margin-bottom: 12px;
    }

    .chain-node {
      display: flex;
      gap: 12px;
      min-height: 48px;
      border-radius: 6px;
      padding: 2px 4px;
      cursor: pointer;
      transition: background 0.2s ease, box-shadow 0.2s ease;

      &:hover {
        background: var(--vault-hover, rgba(212, 175, 55, 0.06));
      }
    }

    .chain-node.glass-focus {
      background: rgba(212, 175, 55, 0.24);
      box-shadow: inset 0 0 0 1px rgba(212, 175, 55, 0.58), 0 0 24px rgba(212, 175, 55, 0.24);
      animation: chainGoldPulse 3s ease-out;
    }

    .chain-indicator {
      display: flex;
      flex-direction: column;
      align-items: center;
      width: 24px;
    }

    .chain-line {
      flex: 1;
      width: 2px;
      background: var(--chain-line-valid, rgba(76, 175, 80, 0.4));
      min-height: 24px;

      &.broken {
        background: var(--chain-line-broken, rgba(244, 67, 54, 0.4));
      }

      &.pending {
        background: var(--chain-line-pending, rgba(157, 179, 199, 0.55));
      }
    }

    .valid-icon {
      color: var(--chain-icon-valid, #4caf50);
      font-size: 24px;
    }

    .invalid-icon {
      color: var(--chain-icon-broken, #f44336);
      font-size: 24px;
    }

    .pending-icon {
      color: var(--chain-icon-pending, #9db3c7);
      font-size: 24px;
      opacity: 1;
    }

    .chain-content {
      display: flex;
      flex-direction: column;
      gap: 2px;
      padding-bottom: 12px;
    }

    .chain-action {
      font-weight: 500;
      color: var(--vault-text);
    }

    code {
      font-family: 'JetBrains Mono', monospace;
      font-size: 12px;
      color: var(--vault-text-secondary);
      cursor: help;
    }

    .chain-timestamp {
      font-size: 11px;
      color: var(--vault-text-secondary);
      opacity: 0.9;
    }

    .integrity-error {
      color: var(--chain-icon-broken, #f44336);
      font-size: 11px;
      font-weight: 700;
      letter-spacing: 0.5px;
    }

    .invalid .chain-content {
      background: rgba(244, 67, 54, 0.08);
      border-radius: 4px;
      padding: 8px;
    }

    @keyframes chainGoldPulse {
      0% {
        background: rgba(212, 175, 55, 0.42);
        box-shadow: inset 0 0 0 1px rgba(212, 175, 55, 0.75), 0 0 34px rgba(212, 175, 55, 0.34);
      }
      60% {
        background: rgba(212, 175, 55, 0.28);
        box-shadow: inset 0 0 0 1px rgba(212, 175, 55, 0.5), 0 0 24px rgba(212, 175, 55, 0.22);
      }
      100% {
        background: rgba(212, 175, 55, 0.18);
        box-shadow: inset 0 0 0 1px rgba(212, 175, 55, 0.32), 0 0 16px rgba(212, 175, 55, 0.12);
      }
    }
  `],
})
export class HashChainViewerComponent implements OnDestroy {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private focusCleanupTimeout: ReturnType<typeof setTimeout> | null = null;
  private focusScheduleTimeout: ReturnType<typeof setTimeout> | null = null;

  readonly entries = input.required<HashChainEntry[]>();
  readonly brokenIds = input<Set<string>>(new Set());
  readonly verified = input(false);
  readonly focusedEntryId = input<string | null>(null);
  readonly entryClicked = output<string>();

  constructor() {
    effect(() => {
      const focusedEntryId = this.focusedEntryId();
      const entries = this.entries();
      if (!focusedEntryId || entries.length === 0) return;

      if (this.focusScheduleTimeout) {
        clearTimeout(this.focusScheduleTimeout);
      }
      this.focusScheduleTimeout = setTimeout(() => {
        this.focusNode(focusedEntryId);
        this.focusScheduleTimeout = null;
      }, 0);
    });
  }

  ngOnDestroy(): void {
    if (this.focusScheduleTimeout) {
      clearTimeout(this.focusScheduleTimeout);
      this.focusScheduleTimeout = null;
    }
    if (this.focusCleanupTimeout) {
      clearTimeout(this.focusCleanupTimeout);
      this.focusCleanupTimeout = null;
    }
  }

  isBroken(id: string): boolean {
    return this.brokenIds().has(id);
  }

  onEntryClick(entry: HashChainEntry): void {
    this.entryClicked.emit(entry.id);
  }

  onEntryKeydown(event: Event, entry: HashChainEntry): void {
    event.preventDefault();
    this.onEntryClick(entry);
  }

  truncateHash(hash: string): string {
    if (hash.length <= 16) return hash;
    return `${hash.slice(0, 8)}...${hash.slice(-8)}`;
  }

  private focusNode(entryId: string): void {
    const node = this.host.nativeElement.querySelector(`[data-entry-id="${entryId}"]`) as HTMLElement | null;
    if (!node) return;

    node.scrollIntoView({ behavior: 'smooth', block: 'center' });
    node.classList.remove('glass-focus');
    // Force reflow so repeated focus on the same node retriggers animation.
    void node.offsetWidth;
    node.classList.add('glass-focus');

    if (this.focusCleanupTimeout) {
      clearTimeout(this.focusCleanupTimeout);
    }
    this.focusCleanupTimeout = setTimeout(() => {
      node.classList.remove('glass-focus');
      this.focusCleanupTimeout = null;
    }, 3000);
  }
}
