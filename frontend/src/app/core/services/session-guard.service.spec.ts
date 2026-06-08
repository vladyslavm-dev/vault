import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';

import { SessionGuardService } from './session-guard.service';
import { AuthStore, type AuthUser } from '../store/auth.store';

class FakeBroadcastChannel {
  static instances: FakeBroadcastChannel[] = [];

  onmessage: ((event: MessageEvent<{ userId: string }>) => void) | null = null;

  constructor(public readonly name: string) {
    FakeBroadcastChannel.instances.push(this);
  }

  postMessage(): void {}

  close(): void {}

  emit(message: { userId: string }): void {
    this.onmessage?.({ data: message } as MessageEvent<{ userId: string }>);
  }

  static reset(): void {
    FakeBroadcastChannel.instances = [];
  }
}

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

describe('SessionGuardService', () => {
  let authStore: ReturnType<typeof injectAuthStore>;
  let navigate: jasmine.Spy;
  let originalBroadcastChannel: typeof BroadcastChannel | undefined;

  beforeEach(() => {
    jasmine.clock().install();
    jasmine.clock().mockDate(new Date('2026-03-10T10:00:00.000Z'));
    FakeBroadcastChannel.reset();
    localStorage.clear();

    originalBroadcastChannel = globalThis.BroadcastChannel;
    (globalThis as { BroadcastChannel?: typeof BroadcastChannel }).BroadcastChannel = FakeBroadcastChannel as unknown as typeof BroadcastChannel;

    navigate = jasmine.createSpy('navigate').and.resolveTo(true);

    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        { provide: Router, useValue: { navigate } },
      ],
    });

    authStore = injectAuthStore();
  });

  afterEach(() => {
    jasmine.clock().uninstall();
    localStorage.clear();
    if (originalBroadcastChannel) {
      globalThis.BroadcastChannel = originalBroadcastChannel;
    } else {
      delete (globalThis as { BroadcastChannel?: typeof BroadcastChannel }).BroadcastChannel;
    }
  });

  it('logs out immediately when initialized with an already expired workspace', () => {
    authStore.setUser(buildUser({ workspaceExpiresAt: new Date(Date.now() - 1_000).toISOString() }));
    authStore.setDemoState('ws-1');

    TestBed.inject(SessionGuardService);
    jasmine.clock().tick(0);

    expect(authStore.user()).toBeNull();
    expect(authStore.demoWorkspaceId()).toBeNull();
    expect(navigate).toHaveBeenCalledWith(['/']);
  });

  it('schedules logout exactly from workspaceExpiresAt', () => {
    authStore.setUser(buildUser({ workspaceExpiresAt: new Date(Date.now() + 5_000).toISOString() }));
    authStore.setDemoState('ws-1');

    TestBed.inject(SessionGuardService);

    jasmine.clock().tick(4_999);
    expect(authStore.user()?.id).toBe('user-1');
    expect(navigate).not.toHaveBeenCalled();

    jasmine.clock().tick(1);
    expect(authStore.user()).toBeNull();
    expect(authStore.demoWorkspaceId()).toBeNull();
    expect(navigate).toHaveBeenCalledWith(['/']);
  });

  it('logs out on a different-user BroadcastChannel message', () => {
    authStore.setUser(buildUser());
    authStore.setDemoState('ws-1');

    TestBed.inject(SessionGuardService);
    FakeBroadcastChannel.instances[0]?.emit({ userId: 'user-2' });

    expect(authStore.user()).toBeNull();
    expect(authStore.demoWorkspaceId()).toBe('ws-1');
    expect(navigate).toHaveBeenCalledWith(['/login']);
  });

  it('ignores same-user BroadcastChannel messages', () => {
    authStore.setUser(buildUser());
    authStore.setDemoState('ws-1');

    TestBed.inject(SessionGuardService);
    FakeBroadcastChannel.instances[0]?.emit({ userId: 'user-1' });

    expect(authStore.user()?.id).toBe('user-1');
    expect(navigate).not.toHaveBeenCalled();
  });
});
