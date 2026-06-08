import { TestBed } from '@angular/core/testing';
import { Subject } from 'rxjs';
import { Event, NavigationEnd, NavigationError, Router } from '@angular/router';

import {
  isRecoverableLazyRouteError,
  NAVIGATION_RECOVERY_RELOADER,
  NAVIGATION_RECOVERY_STORAGE,
  NavigationRecoveryService,
} from './navigation-recovery.service';

describe('NavigationRecoveryService', () => {
  const routerEvents = new Subject<Event>();
  const reload = jasmine.createSpy('reload');
  const storageState = new Map<string, string>();
  const storage = {
    getItem: (key: string) => storageState.get(key) ?? null,
    setItem: (key: string, value: string) => void storageState.set(key, value),
    removeItem: (key: string) => void storageState.delete(key),
    clear: () => storageState.clear(),
    key: () => null,
    length: 0,
  } as unknown as Storage;

  beforeEach(() => {
    storageState.clear();
    reload.calls.reset();

    TestBed.configureTestingModule({
      providers: [
        NavigationRecoveryService,
        { provide: Router, useValue: { events: routerEvents.asObservable() } },
        { provide: NAVIGATION_RECOVERY_STORAGE, useValue: storage },
        { provide: NAVIGATION_RECOVERY_RELOADER, useValue: reload },
      ],
    });

    TestBed.inject(NavigationRecoveryService);
  });

  it('detects recoverable lazy-route failures', () => {
    expect(isRecoverableLazyRouteError(new Error('Failed to fetch dynamically imported module'))).toBeTrue();
    expect(isRecoverableLazyRouteError(new Error('ChunkLoadError: loading chunk failed'))).toBeTrue();
    expect(isRecoverableLazyRouteError(new Error('Random error'))).toBeFalse();
  });

  it('reloads once for a recoverable lazy-route navigation error', () => {
    routerEvents.next(new NavigationError(1, '/dashboard/audit', new Error('Failed to fetch dynamically imported module')));

    expect(reload).toHaveBeenCalledOnceWith('/dashboard/audit');
    expect(storage.getItem('vault.navigation-recovery.url')).toBe('/dashboard/audit');
  });

  it('does not reload twice for the same pending target', () => {
    routerEvents.next(new NavigationError(1, '/dashboard/audit', new Error('ChunkLoadError: loading chunk failed')));
    routerEvents.next(new NavigationError(2, '/dashboard/audit', new Error('ChunkLoadError: loading chunk failed')));

    expect(reload).toHaveBeenCalledTimes(1);
    expect(storage.getItem('vault.navigation-recovery.url')).toBeNull();
  });

  it('clears the recovery flag after successful navigation', () => {
    storage.setItem('vault.navigation-recovery.url', '/dashboard/audit');

    routerEvents.next(new NavigationEnd(1, '/dashboard/audit', '/dashboard/audit'));

    expect(storage.getItem('vault.navigation-recovery.url')).toBeNull();
  });
});
