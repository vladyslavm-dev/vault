import {
  Component,
  inject,
  OnInit,
  OnDestroy,
  signal,
  computed,
} from '@angular/core';
import { MatChipsModule } from '@angular/material/chips';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';

import { AuthStore } from '../../../core/store/auth.store';

@Component({
  selector: 'app-demo-timer',
  standalone: true,
  imports: [MatChipsModule, MatIconModule, MatTooltipModule],
  template: `
    @if (remaining() !== null) {
      <mat-chip
        class="demo-chip"
        [matTooltip]="fullRemainingText()"
      >
        <mat-icon>timer</mat-icon>
        {{ shortRemainingText() }}
      </mat-chip>
    }
  `,
  styles: [`
    .demo-chip {
      background: rgba(255, 152, 0, 0.15);
      color: #ff9800;
      border: 1px solid rgba(255, 152, 0, 0.3);
      cursor: default;
      font-size: 12px;

      mat-icon {
        font-size: 16px;
        width: 16px;
        height: 16px;
        margin-right: 4px;
      }
    }
  `],
})
export class DemoTimerComponent implements OnInit, OnDestroy {
  private readonly authStore = inject(AuthStore);
  private intervalId: ReturnType<typeof setInterval> | null = null;

  readonly remaining = signal<number | null>(null);

  readonly shortRemainingText = computed(() => {
    const ms = this.remaining();
    if (ms == null) return 'Unavailable';
    if (ms <= 0) return 'Expired';

    const totalMinutes = Math.floor(ms / 60_000);
    const hours = Math.floor(totalMinutes / 60);
    const minutes = totalMinutes % 60;

    return hours > 0
      ? `${hours}h ${minutes.toString().padStart(2, '0')}m`
      : `${totalMinutes}m`;
  });

  readonly fullRemainingText = computed(() => {
    const ms = this.remaining();
    if (ms == null) return 'Session timer unavailable';
    if (ms <= 0) return 'Demo workspace has expired';

    const totalMinutes = Math.floor(ms / 60_000);
    const hours = Math.floor(totalMinutes / 60);
    const minutes = totalMinutes % 60;

    return hours > 0
      ? `Demo expires in ${hours} hours and ${minutes} minutes`
      : `Demo expires in ${totalMinutes} minutes`;
  });

  ngOnInit(): void {
    this.updateRemaining();
    this.intervalId = setInterval(() => this.updateRemaining(), 60_000);
  }

  ngOnDestroy(): void {
    if (this.intervalId) {
      clearInterval(this.intervalId);
    }
  }

  private updateRemaining(): void {
    const expiresAt = this.authStore.user()?.workspaceExpiresAt;
    if (!expiresAt) {
      this.remaining.set(null);
      return;
    }

    const left = new Date(expiresAt).getTime() - Date.now();
    this.remaining.set(Math.max(left, 0));
  }
}
