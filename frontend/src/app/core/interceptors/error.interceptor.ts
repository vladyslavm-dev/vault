import { HttpInterceptorFn, HttpErrorResponse } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { ToastService } from '../services/toast.service';

export const errorInterceptor: HttpInterceptorFn = (req, next) => {
  const toast = inject(ToastService);

  return next(req).pipe(
    catchError((error: HttpErrorResponse) => {
      // 401 is handled by auth interceptor, skip here
      if (error.status === 401) {
        return throwError(() => error);
      }

      const detail = error.error?.detail || error.error?.message || '';

      switch (error.status) {
        case 400:
          toast.error(detail || 'Bad request');
          break;
        case 403:
          toast.warning('Access denied');
          break;
        case 404:
          toast.error('Resource not found');
          break;
        case 409:
          toast.error(detail || 'Conflict');
          break;
        case 422:
          toast.error(detail || 'Validation failed');
          break;
        case 0:
          toast.error('Network error — is the backend running?');
          break;
        case 429:
          toast.warning(detail || 'Too many requests. Please wait a moment.');
          break;
        case 500:
          toast.error(detail || 'Server error');
          break;
        default:
          toast.error('An unexpected error occurred');
          break;
      }

      return throwError(() => error);
    }),
  );
};
