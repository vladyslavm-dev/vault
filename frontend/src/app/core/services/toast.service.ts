import { Injectable, inject } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';

@Injectable({ providedIn: 'root' })
export class ToastService {
  private readonly snackBar = inject(MatSnackBar);

  success(msg: string): void {
    this.snackBar.open(msg, 'Close', {
      duration: 3000,
      panelClass: ['toast-success'],
    });
  }

  error(msg: string): void {
    this.snackBar.open(msg, 'Close', {
      duration: 5000,
      panelClass: ['toast-error'],
    });
  }

  warning(msg: string): void {
    this.snackBar.open(msg, 'Close', {
      duration: 4000,
      panelClass: ['toast-warning'],
    });
  }

  info(msg: string): void {
    this.snackBar.open(msg, 'Close', {
      duration: 3000,
      panelClass: ['toast-info'],
    });
  }

  persistent(msg: string): void {
    this.snackBar.open(msg, 'Dismiss', {
      panelClass: ['toast-persistent'],
    });
  }
}
