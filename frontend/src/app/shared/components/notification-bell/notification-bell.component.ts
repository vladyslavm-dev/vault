import {
  Component,
  inject,
  OnInit,
  OnDestroy,
  signal,
  computed,
  effect,
  untracked,
  ViewChild,
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatButtonModule } from '@angular/material/button';
import { MatBadgeModule } from '@angular/material/badge';
import { MatMenuModule, MatMenuTrigger } from '@angular/material/menu';
import { MatDividerModule } from '@angular/material/divider';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../../environments/environment';

import { ApiService } from '../../../core/services/api.service';
import { SoundService } from '../../../core/services/sound.service';
import { ToastService } from '../../../core/services/toast.service';
import { WebSocketService } from '../../../core/services/websocket.service';
import { RelativeTimePipe } from '../../pipes/relative-time.pipe';

export interface Notification {
  id: string;
  userId: string;
  title: string;
  message: string;
  type: string;
  read: boolean;
  referenceId?: string;
  workspaceId: string;
  createdAt: string;
  openable: boolean;
  resolutionState: 'DIRECT' | 'UNAVAILABLE';
  targetType: 'QUEUE_ROW' | 'ASSET_DETAIL' | 'UNAVAILABLE';
}

interface NotificationResolveResponse {
  action: 'ROUTE' | 'TOAST_ONLY';
  targetType: 'QUEUE_ROW' | 'ASSET_DETAIL' | 'UNAVAILABLE';
  route: string | null;
  query: Record<string, string> | null;
  message: string | null;
  markRead: boolean;
}

const ICON_MAP: Record<string, string> = {
  APPROVAL_REQUESTED: 'pending_actions',
  APPROVAL_GRANTED: 'check_circle',
  APPROVAL_REJECTED: 'cancel',
  TRANSFER_REQUESTED: 'swap_horiz',
  TRANSFER_COMPLETED: 'done_all',
  TRANSFER_REJECTED: 'close',
  INTEGRITY_ALERT: 'gpp_bad',
  ASSET_ACTIVATED: 'check_circle',
  ASSET_DISPOSED: 'inventory_2',
  ASSET_PENDING_DISPOSAL: 'hourglass_top',
  ISSUE_REPORTED: 'error',
  ISSUE_REPORT_REJECTED: 'cancel',
};

const COLOR_MAP: Record<string, string> = {
  APPROVAL_REQUESTED: '#ffa726',
  APPROVAL_GRANTED: '#66bb6a',
  APPROVAL_REJECTED: '#ef5350',
  TRANSFER_REQUESTED: '#42a5f5',
  TRANSFER_COMPLETED: '#66bb6a',
  TRANSFER_REJECTED: '#ef5350',
  INTEGRITY_ALERT: '#ef5350',
  ASSET_ACTIVATED: '#66bb6a',
  ASSET_DISPOSED: '#b0bec5',
  ASSET_PENDING_DISPOSAL: '#ffa726',
  ISSUE_REPORTED: '#ffa726',
  ISSUE_REPORT_REJECTED: '#ef5350',
};

const APPROVAL_TYPES = new Set([
  'APPROVAL_REQUESTED',
  'APPROVAL_GRANTED',
  'APPROVAL_REJECTED',
]);

const TOAST_PRIORITY_TYPES = new Set([
  'APPROVAL_REQUESTED',
  'APPROVAL_GRANTED',
  'APPROVAL_REJECTED',
  'TRANSFER_REQUESTED',
  'TRANSFER_COMPLETED',
  'TRANSFER_REJECTED',
  'INTEGRITY_ALERT',
]);

@Component({
  selector: 'app-notification-bell',
  standalone: true,
  imports: [
    MatIconModule,
    MatButtonModule,
    MatBadgeModule,
    MatMenuModule,
    MatDividerModule,
    MatTooltipModule,
    RelativeTimePipe,
  ],
  template: `
    <button
      mat-icon-button
      [matBadge]="unreadCount()"
      [matBadgeHidden]="unreadCount() === 0"
      matBadgeColor="warn"
      matBadgeSize="small"
      [matMenuTriggerFor]="notifMenu"
      matTooltip="Notifications"
      (menuOpened)="onMenuOpen()"
    >
      <mat-icon>notifications</mat-icon>
    </button>

    <mat-menu #notifMenu="matMenu" class="notification-menu" xPosition="before">
      <div
        class="notif-header"
        (click)="$event.stopPropagation()"
        (keydown.enter)="$event.stopPropagation()"
        (keydown.space)="$event.stopPropagation(); $event.preventDefault()"
        tabindex="-1"
      >
        <span class="notif-title">Notifications</span>
        <div class="notif-actions">
          @if (unreadCount() > 0) {
            <button mat-button color="primary" (click)="markAllRead()">
              <mat-icon>done_all</mat-icon>
              Read all
            </button>
          }
          @if (notifications().length > 0) {
            <button mat-button color="warn" (click)="clearAll()">
              <mat-icon>delete_sweep</mat-icon>
              Clear
            </button>
          }
        </div>
      </div>

      <mat-divider />

      <div
        class="notif-list"
        (click)="$event.stopPropagation()"
        (keydown.enter)="$event.stopPropagation()"
        (keydown.space)="$event.stopPropagation(); $event.preventDefault()"
        tabindex="-1"
      >
        @if (notifications().length === 0) {
          <div class="empty-state">
            <mat-icon class="empty-icon">notifications_none</mat-icon>
            <span>No notifications yet.</span>
          </div>
        }

        @for (notif of notifications(); track notif.id) {
          <button
            mat-menu-item
            class="notif-item"
            [class.unread]="!notif.read"
            (click)="markReadOnly(notif)"
          >
            <mat-icon [style.color]="getColor(notif.type)">{{ getIcon(notif.type) }}</mat-icon>
            <div class="notif-content">
              <div class="notif-title-row">
                <span class="notif-item-title" [class.notif-bold]="!notif.read">{{ notif.title }}</span>
                @if (notif.openable) {
                  <span
                    class="notif-open-link"
                    (click)="openReference(notif, $event)"
                    (keydown.enter)="openReference(notif, $event)"
                    (keydown.space)="openReference(notif, $event); $event.preventDefault()"
                    tabindex="0"
                    role="link"
                  >
                    Open
                  </span>
                }
              </div>
              <span class="notif-message">{{ notif.message }}</span>
              <span class="notif-time">{{ notif.createdAt | relativeTime }}</span>
            </div>
          </button>
        }
      </div>
    </mat-menu>
  `,
  styles: [`
    ::ng-deep .notification-menu {
      min-width: 400px !important;
      max-width: 440px !important;
    }

    .notif-header {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding: 12px 16px;

      .notif-title {
        font-weight: 700;
        font-size: 15px;
      }

      .notif-actions {
        display: flex;
        gap: 4px;

        button {
          font-size: 12px;
          line-height: 1;

          mat-icon {
            font-size: 16px;
            width: 16px;
            height: 16px;
            margin-right: 2px;
          }
        }
      }
    }

    .notif-list {
      max-height: 400px;
      overflow-y: auto;
    }

    .empty-state {
      padding: 32px 16px;
      text-align: center;
      color: var(--vault-text-secondary, rgba(255, 255, 255, 0.4));
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 8px;

      .empty-icon {
        font-size: 36px;
        width: 36px;
        height: 36px;
        opacity: 0.4;
      }
    }

    .notif-item {
      height: auto !important;
      min-height: 56px;
      padding: 8px 16px !important;
      white-space: normal !important;
      line-height: 1.4;
      cursor: default;
    }

    .unread {
      background: rgba(212, 175, 55, 0.06);
    }

    .notif-content {
      display: flex;
      flex-direction: column;
      gap: 2px;
      overflow: hidden;
      min-width: 0;
      flex: 1;
    }

    .notif-title-row {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
      min-width: 0;
    }

    .notif-item-title {
      font-size: 13px;
      min-width: 0;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }

    .notif-bold {
      font-weight: 600;
    }

    .notif-open-link {
      color: rgba(143, 211, 255, 0.72);
      font-size: 12px;
      font-weight: 600;
      cursor: pointer;
      line-height: 1;
      flex-shrink: 0;
      text-decoration: none;
      transition: color 140ms ease, text-decoration-color 140ms ease;
    }

    .notif-open-link:hover {
      color: #c9ebff;
      text-decoration: underline;
    }

    .notif-open-link:focus-visible {
      color: #d8f2ff;
      text-decoration: underline;
      outline: none;
    }

    .notif-message {
      font-size: 12px;
      color: var(--vault-text-secondary, rgba(255, 255, 255, 0.5));
      display: -webkit-box;
      -webkit-box-orient: vertical;
      -webkit-line-clamp: 2;
      overflow: hidden;
      white-space: normal;
    }

    .notif-time {
      font-size: 11px;
      color: var(--vault-text-secondary, rgba(255, 255, 255, 0.35));
    }

  `],
})
export class NotificationBellComponent implements OnInit, OnDestroy {
  @ViewChild(MatMenuTrigger) private menuTrigger?: MatMenuTrigger;

  private readonly api = inject(ApiService);
  private readonly sound = inject(SoundService);
  private readonly toast = inject(ToastService);
  private readonly wsService = inject(WebSocketService);
  private readonly router = inject(Router);

  readonly notifications = signal<Notification[]>([]);

  readonly unreadCount = computed(
    () => this.notifications().filter((n) => !n.read).length,
  );

  private readonly titleEffect = effect(() => {
    const count = this.unreadCount();
    const base = 'Vault';
    document.title = count > 0 ? `(${count}) ${base}` : base;
  });

  private fetchVersion = 0;
  private navigationInProgress = false;
  private focusTickCounter = 0;
  private lastFetchDiagnosticAt = 0;

  constructor() {
    effect(() => {
      const count = this.wsService.notificationEvent();
      if (count > 0) {
        untracked(() => {
          this.sound.playNotificationSound();
          this.fetchNotifications(true);
        });
      }
    });
  }

  ngOnInit(): void {
    this.fetchNotifications(false);
  }

  ngOnDestroy(): void {
    document.title = 'Vault';
  }

  onMenuOpen(): void {
    this.fetchNotifications(false);
  }

  async markReadOnly(notif: Notification): Promise<void> {
    await this.markRead(notif);
  }

  async openReference(notif: Notification, event: Event): Promise<void> {
    event.stopPropagation();
    if (!notif.openable || this.navigationInProgress) return;
    this.navigationInProgress = true;

    await this.markRead(notif);
    this.menuTrigger?.closeMenu();

    try {
      const resolution = await firstValueFrom(
        this.api.post<NotificationResolveResponse>(`/notifications/${notif.id}/resolve`, {}),
      );

      if (resolution.action === 'ROUTE' && resolution.route) {
        const queryWithFocusTick = resolution.query && resolution.query['focus']
          ? { ...resolution.query, focusTick: this.nextFocusTick() }
          : resolution.query;
        const query = queryWithFocusTick ? new URLSearchParams(queryWithFocusTick).toString() : '';
        const target = query ? `${resolution.route}?${query}` : resolution.route;
        const navigated = await this.router.navigateByUrl(target);
        if (!navigated) {
          if (queryWithFocusTick?.['focus']) {
            if (!environment.production) {
              console.warn('[notification-bell] Notification focus navigation returned false.', {
                notificationId: notif.id,
                target,
                resolution,
              });
            }
            return;
          }
          this.devDiagnostic('Notification route navigation returned false.', {
            notificationId: notif.id,
            target,
            resolution,
          });
        }
        return;
      }
      this.devDiagnostic('Notification resolver returned a non-routable result.', {
        notificationId: notif.id,
        resolution,
      });
    } catch (error) {
      this.devDiagnostic('Notification open failed.', {
        notificationId: notif.id,
        error,
      });
    } finally {
      this.navigationInProgress = false;
    }
  }

  private nextFocusTick(): string {
    this.focusTickCounter += 1;
    return `${Date.now()}-${this.focusTickCounter}`;
  }

  private async markRead(notif: Notification): Promise<void> {
    if (!notif.read) {
      this.notifications.update((list) =>
        list.map((n) => (n.id === notif.id ? { ...n, read: true } : n)),
      );

      try {
        await firstValueFrom(this.api.put(`/notifications/${notif.id}/read`, {}));
      } catch {
        this.notifications.update((list) =>
          list.map((n) => (n.id === notif.id ? { ...n, read: false } : n)),
        );
      }
    }
  }

  async markAllRead(): Promise<void> {
    const before = this.notifications();
    this.notifications.update((list) => list.map((n) => ({ ...n, read: true })));

    try {
      await firstValueFrom(this.api.put('/notifications/read-all', {}));
    } catch {
      this.notifications.set(before);
    }
  }

  async clearAll(): Promise<void> {
    const before = this.notifications();
    this.notifications.set([]);

    try {
      await firstValueFrom(this.api.delete('/notifications'));
    } catch {
      this.notifications.set(before);
    }
  }

  getIcon(type: string): string {
    return ICON_MAP[type] ?? 'notifications';
  }

  getColor(type: string): string {
    return COLOR_MAP[type] ?? '#90a4ae';
  }

  private normalizeNotifications(list: Notification[]): Notification[] {
    const byId = new Map<string, Notification>();
    for (const item of list) byId.set(item.id, item);

    return Array.from(byId.values()).sort((a, b) => {
      const aRaw = Date.parse(a.createdAt);
      const bRaw = Date.parse(b.createdAt);
      const aTs = Number.isNaN(aRaw) ? 0 : aRaw;
      const bTs = Number.isNaN(bRaw) ? 0 : bRaw;
      if (bTs !== aTs) return bTs - aTs;
      return b.id.localeCompare(a.id);
    });
  }

  private async fetchNotifications(showArrivalFeedback: boolean): Promise<void> {
    const version = ++this.fetchVersion;

    try {
      const result = await firstValueFrom(
        this.api.get<Notification[]>('/notifications'),
      );

      // Ignore stale responses from older in-flight fetches.
      if (version !== this.fetchVersion) return;

      const beforeIds = new Set(this.notifications().map((n) => n.id));
      const normalized = this.normalizeNotifications(result);
      this.notifications.set(normalized);

      if (showArrivalFeedback) {
        const newItems = normalized.filter((n) => !beforeIds.has(n.id));
        this.showPriorityToast(newItems);
      }
    } catch (error) {
      const now = Date.now();
      if (!environment.production && now - this.lastFetchDiagnosticAt >= 10_000) {
        this.lastFetchDiagnosticAt = now;
        this.devDiagnostic('Notification refresh failed.', { error });
      }
    }
  }

  private showPriorityToast(newItems: Notification[]): void {
    const newestPriority = newItems.find((n) => TOAST_PRIORITY_TYPES.has(n.type));
    if (!newestPriority) return;

    if (newestPriority.type === 'INTEGRITY_ALERT') {
      this.toast.error(newestPriority.title);
      return;
    }

    if (APPROVAL_TYPES.has(newestPriority.type)) {
      this.toast.warning(newestPriority.title);
      return;
    }

    this.toast.info(newestPriority.title);
  }

  private devDiagnostic(message: string, details?: unknown): void {
    if (environment.production) return;
    console.warn(`[notification-bell] ${message}`, details);
    this.toast.warning(`[DEV] ${message}`);
  }
}
