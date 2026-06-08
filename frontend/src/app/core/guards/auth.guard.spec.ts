import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, UrlTree, type ActivatedRouteSnapshot, type RouterStateSnapshot } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';

import { authGuard } from './auth.guard';
import { AuthStore, type AuthUser } from '../store/auth.store';

function buildUser(overrides: Partial<AuthUser> = {}): AuthUser {
  return {
    id: 'user-1',
    email: 'user@example.com',
    role: 'ADMIN',
    workspaceId: 'ws-1',
    displayName: 'Admin',
    workspaceExpiresAt: new Date(Date.now() + 60_000).toISOString(),
    ...overrides,
  };
}

const injectAuthStore = () => TestBed.inject(AuthStore);

describe('authGuard', () => {
  let authStore: ReturnType<typeof injectAuthStore>;
  let router: Router;

  beforeEach(() => {
    jasmine.clock().install();
    jasmine.clock().mockDate(new Date('2026-03-10T10:00:00.000Z'));
    localStorage.clear();

    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
      ],
    });

    authStore = injectAuthStore();
    router = TestBed.inject(Router);
  });

  afterEach(() => {
    jasmine.clock().uninstall();
    localStorage.clear();
  });

  it('allows a valid user', () => {
    authStore.setUser(buildUser());

    const result = TestBed.runInInjectionContext(() => authGuard(
      {} as ActivatedRouteSnapshot,
      { url: '/dashboard' } as RouterStateSnapshot,
    ));

    expect(result).toBeTrue();
  });

  it('rejects expired stored user and clears auth state', () => {
    authStore.setUser(buildUser({ workspaceExpiresAt: new Date(Date.now() - 1_000).toISOString() }));
    authStore.setDemoState('ws-1');

    const result = TestBed.runInInjectionContext(() => authGuard(
      {} as ActivatedRouteSnapshot,
      { url: '/asset/asset-1' } as RouterStateSnapshot,
    ));

    expect(router.serializeUrl(result as UrlTree)).toBe('/');
    expect(authStore.user()).toBeNull();
    expect(authStore.demoWorkspaceId()).toBeNull();
  });
});
