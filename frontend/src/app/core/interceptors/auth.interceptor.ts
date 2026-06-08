import { HttpInterceptorFn, HttpErrorResponse } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, from, switchMap, throwError } from 'rxjs';
import { AuthStore } from '../store/auth.store';

// Shared refresh state prevents concurrent 401s from starting multiple refresh calls.
let isRefreshing = false;
let refreshPromise: Promise<boolean> | null = null;

export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const authStore = inject(AuthStore);
  const router = inject(Router);

  return next(req).pipe(
    catchError((error: HttpErrorResponse) => {
      if (error.status !== 401 || req.url.includes('/auth/refresh')) {
        return throwError(() => error);
      }

      if (!isRefreshing) {
        isRefreshing = true;
        refreshPromise = authStore.refreshToken().finally(() => {
          isRefreshing = false;
          refreshPromise = null;
        });
      }

      return from(refreshPromise!).pipe(
        switchMap((success) => {
          if (success) {
            return next(req);
          }
          authStore.clearUser();
          router.navigate(['/login']);
          return throwError(() => error);
        }),
        catchError(() => {
          authStore.clearUser();
          router.navigate(['/login']);
          return throwError(() => error);
        }),
      );
    }),
  );
};
