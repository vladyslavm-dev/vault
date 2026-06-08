import { CanActivateFn, Router } from '@angular/router';
import { inject } from '@angular/core';
import { AuthStore } from '../store/auth.store';

export const authGuard: CanActivateFn = (_route, state) => {
  const authStore = inject(AuthStore);
  const router = inject(Router);
  const user = authStore.user();

  if (user) {
    const expiresAt = user.workspaceExpiresAt;
    if (!expiresAt || Date.now() < new Date(expiresAt).getTime()) {
      return true;
    }

    authStore.clearUser();
    authStore.clearDemoState();
    return router.createUrlTree(['/']);
  }

  return router.createUrlTree(['/login'], {
    queryParams: { returnUrl: state.url },
  });
};
