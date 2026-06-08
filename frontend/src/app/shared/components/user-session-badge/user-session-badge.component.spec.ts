import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';

import { AuthStore, type AuthUser } from '../../../core/store/auth.store';
import { UserSessionBadgeComponent } from './user-session-badge.component';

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

describe('UserSessionBadgeComponent', () => {
  let authStore: ReturnType<typeof injectAuthStore>;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      imports: [UserSessionBadgeComponent],
      providers: [provideHttpClient()],
    });
    authStore = injectAuthStore();
    authStore.setUser(buildUser());
  });

  afterEach(() => {
    localStorage.clear();
  });

  it('formats tooltip countdown without rounding back up to 24h 00m', () => {
    const fixture = TestBed.createComponent(UserSessionBadgeComponent);
    const component = fixture.componentInstance;

    component.remaining.set(24 * 60 * 60 * 1000);
    expect(component.tooltip()).toBe('Session expires in 24h 00m');

    component.remaining.set((24 * 60 * 60 * 1000) - 1_000);
    expect(component.tooltip()).toBe('Session expires in 23h 59m');

    component.remaining.set(0);
    expect(component.tooltip()).toBe('Demo expired');
  });
});
