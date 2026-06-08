import { Injectable, InjectionToken, inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationEnd, NavigationError, Router } from '@angular/router';

export const NAVIGATION_RECOVERY_STORAGE = new InjectionToken<Storage>(
  'NAVIGATION_RECOVERY_STORAGE',
  {
    factory: () => sessionStorage,
  },
);

export const NAVIGATION_RECOVERY_RELOADER = new InjectionToken<(url: string) => void>(
  'NAVIGATION_RECOVERY_RELOADER',
  {
    factory: () => (url: string) => window.location.assign(url),
  },
);

const RECOVERY_KEY = 'vault.navigation-recovery.url';

export function isRecoverableLazyRouteError(error: unknown): boolean {
  const message = error instanceof Error
    ? `${error.name}: ${error.message}`
    : `${error ?? ''}`;

  return [
    'ChunkLoadError',
    'Failed to fetch dynamically imported module',
    'Importing a module script failed',
    'Failed to import',
  ].some((marker) => message.includes(marker));
}

@Injectable({ providedIn: 'root' })
export class NavigationRecoveryService {
  private readonly router = inject(Router);
  private readonly storage = inject(NAVIGATION_RECOVERY_STORAGE);
  private readonly reload = inject(NAVIGATION_RECOVERY_RELOADER);

  constructor() {
    this.router.events
      .pipe(takeUntilDestroyed())
      .subscribe((event) => {
        if (event instanceof NavigationEnd) {
          this.clearRecoveryFlag(event.urlAfterRedirects);
          return;
        }

        if (!(event instanceof NavigationError)) return;
        this.handleNavigationError(event);
      });
  }

  private handleNavigationError(event: NavigationError): void {
    if (!isRecoverableLazyRouteError(event.error)) return;

    const pendingUrl = this.storage.getItem(RECOVERY_KEY);
    if (pendingUrl === event.url) {
      this.storage.removeItem(RECOVERY_KEY);
      return;
    }

    this.storage.setItem(RECOVERY_KEY, event.url);
    this.reload(event.url);
  }

  private clearRecoveryFlag(url: string): void {
    if (this.storage.getItem(RECOVERY_KEY) !== url) return;
    this.storage.removeItem(RECOVERY_KEY);
  }
}
