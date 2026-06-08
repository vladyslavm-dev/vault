import {
  AfterViewInit,
  Component,
  ElementRef,
  HostListener,
  inject,
  OnInit,
  OnDestroy,
  signal,
  computed,
  ViewChild,
} from '@angular/core';
import { MatTooltipModule } from '@angular/material/tooltip';

import { AuthStore } from '../../../core/store/auth.store';

const ROLE_COLORS: Record<string, string> = {
  ADMIN: '#C62828',
  VAULT_MANAGER: '#6A1B9A',
  CUSTODIAN: '#1565C0',
  AUDITOR: '#2E7D32',
};

@Component({
  selector: 'app-user-session-badge',
  standalone: true,
  imports: [MatTooltipModule],
  template: `
    @if (user(); as u) {
      <div class="session-badge">
        <span class="badge-role" [style.background]="roleColor()">
          {{ u.role.replace('_', ' ') }}
        </span>
        <span
          class="badge-name"
          [matTooltip]="tooltip()"
          matTooltipPosition="below"
        >
          <span #nameText>{{ u.displayName }}</span>
        </span>
      </div>
    }
  `,
  styles: [`
    .session-badge {
      display: inline-flex;
      border-radius: 16px;
      overflow: hidden;
      border: 1px solid rgba(255, 255, 255, 0.12);
    }

    .badge-role {
      padding: 2px 12px;
      font-size: 11px;
      font-weight: 700;
      color: #fff;
      display: flex;
      align-items: center;
      letter-spacing: 0.3px;
      white-space: nowrap;
    }

    .badge-name {
      padding: 2px 12px;
      font-size: 11px;
      font-weight: 500;
      color: rgba(255, 255, 255, 0.85);
      background: rgba(255, 255, 255, 0.06);
      display: flex;
      align-items: center;
      cursor: default;
      white-space: nowrap;
      max-width: 160px;

      span {
        overflow: hidden;
        text-overflow: ellipsis;
      }
    }

    @media (max-width: 600px) {
      .session-badge {
        display: none;
      }
    }
  `],
})
export class UserSessionBadgeComponent implements OnInit, AfterViewInit, OnDestroy {
  @ViewChild('nameText')
  private nameText?: ElementRef<HTMLSpanElement>;

  private readonly authStore = inject(AuthStore);
  private intervalId: ReturnType<typeof setInterval> | null = null;

  readonly user = computed(() => this.authStore.user());
  readonly roleColor = computed(() => {
    const role = this.user()?.role ?? '';
    return ROLE_COLORS[role] ?? '#1565C0';
  });

  readonly remaining = signal<number | null>(null);
  readonly isDisplayNameTruncated = signal(false);

  readonly tooltip = computed(() => {
    const name = this.user()?.displayName ?? '';
    const isTruncated = this.isDisplayNameTruncated();
    const ms = this.remaining();

    if (ms == null) {
      return isTruncated ? `${name} — Session timer unavailable` : 'Session timer unavailable';
    }

    if (ms <= 0) return isTruncated ? `${name} — Demo expired` : 'Demo expired';

    const hours = Math.floor(ms / (60 * 60 * 1000));
    const minutes = Math.floor((ms % (60 * 60 * 1000)) / (60 * 1000));

    const countdown = hours > 0
      ? `Session expires in ${hours}h ${minutes.toString().padStart(2, '0')}m`
      : `Session expires in ${minutes}m`;
    return isTruncated ? `${name} — ${countdown}` : countdown;
  });

  ngOnInit(): void {
    this.tick();
    this.intervalId = setInterval(() => this.tick(), 60_000);
  }

  ngAfterViewInit(): void {
    this.updateDisplayNameTruncation();
  }

  ngOnDestroy(): void {
    if (this.intervalId) clearInterval(this.intervalId);
  }

  @HostListener('window:resize')
  onWindowResize(): void {
    this.updateDisplayNameTruncation();
  }

  private tick(): void {
    const expiresAt = this.user()?.workspaceExpiresAt;
    if (!expiresAt) {
      this.remaining.set(null);
      return;
    }

    const deadline = new Date(expiresAt).getTime();
    this.remaining.set(Math.max(deadline - Date.now(), 0));
  }

  private updateDisplayNameTruncation(): void {
    const el = this.nameText?.nativeElement;
    if (!el) return;

    // Real overflow detection is more accurate than string-length heuristics.
    this.isDisplayNameTruncated.set(el.scrollWidth > el.clientWidth);
  }
}
