import { inject } from '@angular/core';
import {
  signalStore,
  withState,
  withMethods,
  patchState,
} from '@ngrx/signals';
import { HttpClient } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../environments/environment';

export interface AuthUser {
  id: string;
  email: string;
  role: 'ADMIN' | 'VAULT_MANAGER' | 'CUSTODIAN' | 'AUDITOR';
  workspaceId: string;
  displayName: string;
  workspaceExpiresAt: string | null;
}

export interface AuthState {
  user: AuthUser | null;
  demoStartedAt: string | null;
  demoWorkspaceId: string | null;
}

const STORAGE_KEY = 'vault-auth-store';

function loadFromStorage(): Partial<AuthState> {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    return raw ? JSON.parse(raw) : {};
  } catch {
    return {};
  }
}

function saveToStorage(state: AuthState): void {
  localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
}

const initialState: AuthState = {
  user: null,
  demoStartedAt: null,
  demoWorkspaceId: null,
  ...loadFromStorage(),
};

export const AuthStore = signalStore(
  { providedIn: 'root' },
  withState(initialState),
  withMethods((store) => {
    const http = inject(HttpClient);

    return {
      setUser(user: AuthUser): void {
        const normalizedUser: AuthUser = {
          ...user,
          workspaceExpiresAt: user.workspaceExpiresAt ?? null,
        };
        patchState(store, { user: normalizedUser });
        saveToStorage({ ...store, user: normalizedUser, demoStartedAt: store.demoStartedAt(), demoWorkspaceId: store.demoWorkspaceId() } as AuthState);
      },

      clearUser(): void {
        patchState(store, { user: null });
        saveToStorage({ user: null, demoStartedAt: store.demoStartedAt(), demoWorkspaceId: store.demoWorkspaceId() });
      },

      // Reset timer when workspace is new OR changed (cleanup replaced the old one)
      setDemoState(demoWorkspaceId: string): void {
        const existing = store.demoWorkspaceId();
        const isNewOrChanged = !existing || existing !== demoWorkspaceId;
        const demoStartedAt = isNewOrChanged
          ? new Date().toISOString()
          : store.demoStartedAt();
        patchState(store, { demoStartedAt, demoWorkspaceId });
        saveToStorage({ user: store.user(), demoStartedAt, demoWorkspaceId });
      },

      clearDemoState(): void {
        patchState(store, { demoStartedAt: null, demoWorkspaceId: null });
        saveToStorage({ user: store.user(), demoStartedAt: null, demoWorkspaceId: null });
      },

      async refreshToken(): Promise<boolean> {
        try {
          // Refresh returns 204 No Content — cookies are rotated server-side.
          // Re-fetch current user via /auth/me to update store.
          await firstValueFrom(
            http.post<void>(`${environment.apiUrl}/auth/refresh`, {}, { withCredentials: true }),
          );
          const user = await firstValueFrom(
            http.get<AuthUser>(`${environment.apiUrl}/auth/me`, { withCredentials: true }),
          );
          const normalizedUser: AuthUser = {
            ...user,
            workspaceExpiresAt: user.workspaceExpiresAt ?? null,
          };
          patchState(store, { user: normalizedUser });
          saveToStorage({ user: normalizedUser, demoStartedAt: store.demoStartedAt(), demoWorkspaceId: store.demoWorkspaceId() });
          return true;
        } catch {
          patchState(store, { user: null });
          saveToStorage({ user: null, demoStartedAt: store.demoStartedAt(), demoWorkspaceId: store.demoWorkspaceId() });
          return false;
        }
      },
    };
  }),
);
