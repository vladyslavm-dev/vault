import { Injectable, OnDestroy, effect, inject } from '@angular/core';
import { Router } from '@angular/router';
import { AuthStore, type AuthUser } from '../store/auth.store';

interface SessionMessage {
  userId: string;
}

@Injectable({ providedIn: 'root' })
export class SessionGuardService implements OnDestroy {
  private readonly router = inject(Router);
  private readonly authStore = inject(AuthStore);
  private readonly channel = typeof BroadcastChannel === 'undefined'
    ? null
    : new BroadcastChannel('vault-session');

  private expiryTimeoutId: ReturnType<typeof setTimeout> | null = null;
  private lastBroadcastUserId: string | null = null;

  private readonly sessionEffect = effect(() => {
    const user = this.authStore.user();
    this.scheduleExpiry(user);

    const nextUserId = user?.id ?? null;
    if (nextUserId && nextUserId !== this.lastBroadcastUserId) {
      this.channel?.postMessage({ userId: nextUserId } satisfies SessionMessage);
    }
    this.lastBroadcastUserId = nextUserId;
  });

  constructor() {
    if (!this.channel) {
      return;
    }

    this.channel.onmessage = (event: MessageEvent<SessionMessage>) => {
      const currentUser = this.authStore.user();
      if (!currentUser || event.data.userId === currentUser.id) {
        return;
      }

      this.clearScheduledExpiry();
      this.authStore.clearUser();
      void this.router.navigate(['/login']);
    };
  }

  private scheduleExpiry(user: AuthUser | null): void {
    this.clearScheduledExpiry();

    const expiresAt = user?.workspaceExpiresAt;
    if (!expiresAt) {
      return;
    }

    const delayMs = new Date(expiresAt).getTime() - Date.now();
    if (delayMs <= 0) {
      this.expireDemoSession();
      return;
    }

    this.expiryTimeoutId = setTimeout(() => this.expireDemoSession(), delayMs);
  }

  private expireDemoSession(): void {
    this.clearScheduledExpiry();

    if (!this.authStore.user()) {
      return;
    }

    this.authStore.clearUser();
    this.authStore.clearDemoState();
    void this.router.navigate(['/']);
  }

  private clearScheduledExpiry(): void {
    if (!this.expiryTimeoutId) {
      return;
    }

    clearTimeout(this.expiryTimeoutId);
    this.expiryTimeoutId = null;
  }

  ngOnDestroy(): void {
    this.clearScheduledExpiry();
    this.channel?.close();
  }
}
