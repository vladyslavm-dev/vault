import { CanActivateFn, Router } from '@angular/router';
import { inject } from '@angular/core';
import { AuthStore } from '../store/auth.store';
import { ToastService } from '../services/toast.service';

export const roleGuard: CanActivateFn = (route) => {
  const authStore = inject(AuthStore);
  const router = inject(Router);
  const toast = inject(ToastService);

  const allowedRoles: string[] = route.data?.['roles'] ?? [];
  const user = authStore.user();

  if (user && allowedRoles.includes(user.role)) {
    return true;
  }

  toast.warning('You do not have permission to access this page');
  return router.createUrlTree(['/dashboard']);
};
