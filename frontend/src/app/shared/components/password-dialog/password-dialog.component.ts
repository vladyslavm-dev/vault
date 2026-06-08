import { Component, inject } from '@angular/core';
import { MatDialogModule, MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Clipboard } from '@angular/cdk/clipboard';

import { ToastService } from '../../../core/services/toast.service';

export interface PasswordDialogData {
  title: string;
  displayName: string;
  password: string;
}

@Component({
  selector: 'app-password-dialog',
  standalone: true,
  imports: [MatDialogModule, MatButtonModule, MatIconModule, MatTooltipModule],
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content>
      <p class="info">New password for <strong>{{ data.displayName }}</strong> (shown once):</p>
      <div class="password-box">
        <code>{{ data.password }}</code>
        <button mat-icon-button matTooltip="Copy password" (click)="copy()">
          <mat-icon>content_copy</mat-icon>
        </button>
      </div>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-raised-button color="primary" (click)="dialogRef.close()">Done</button>
    </mat-dialog-actions>
  `,
  styles: [`
    .info {
      color: var(--vault-text-secondary);
      font-size: 14px;
      margin-bottom: 12px;
    }

    .password-box {
      display: flex;
      align-items: center;
      gap: 8px;
      background: var(--vault-surface-light);
      border: 1px solid var(--vault-border);
      border-radius: 8px;
      padding: 12px 16px;

      code {
        flex: 1;
        font-size: 15px;
        font-family: 'Roboto Mono', monospace;
        color: var(--vault-accent);
        letter-spacing: 0.5px;
        word-break: break-all;
      }
    }
  `],
})
export class PasswordDialogComponent {
  readonly data = inject<PasswordDialogData>(MAT_DIALOG_DATA);
  readonly dialogRef = inject(MatDialogRef<PasswordDialogComponent>);
  private readonly clipboard = inject(Clipboard);
  private readonly toast = inject(ToastService);

  copy(): void {
    this.clipboard.copy(this.data.password);
    this.toast.success('Password copied to clipboard');
  }
}
