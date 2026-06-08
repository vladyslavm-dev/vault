import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { ReactiveFormsModule, FormBuilder, Validators } from '@angular/forms';
import { Clipboard } from '@angular/cdk/clipboard';
import { firstValueFrom } from 'rxjs';

import { ApiService } from '../../../core/services/api.service';
import { ToastService } from '../../../core/services/toast.service';
import { ConfirmDialogComponent, ConfirmDialogData } from '../confirm-dialog/confirm-dialog.component';

interface CreateUserResponse {
  id: string;
  displayName: string;
  role: string;
  generatedPassword: string;
}

@Component({
  selector: 'app-create-user-dialog',
  standalone: true,
  imports: [
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatIconModule,
    MatProgressSpinnerModule,
  ],
  template: `
    <h2 mat-dialog-title>Create New User</h2>

    @if (!generatedPassword()) {
      <mat-dialog-content>
        <form [formGroup]="form" class="form-layout">
          <mat-form-field appearance="outline">
            <mat-label>Display Name</mat-label>
            <input matInput formControlName="displayName" maxlength="20" />
            @if (form.controls.displayName.hasError('required')) {
              <mat-error>Required</mat-error>
            } @else if (form.controls.displayName.hasError('minlength')) {
              <mat-error>Minimum 3 characters</mat-error>
            } @else if (form.controls.displayName.hasError('maxlength')) {
              <mat-error>Maximum 20 characters</mat-error>
            }
          </mat-form-field>

          <mat-form-field appearance="outline">
            <mat-label>Role</mat-label>
            <mat-select formControlName="role">
              <mat-option value="VAULT_MANAGER">Vault Manager</mat-option>
              <mat-option value="CUSTODIAN">Custodian</mat-option>
              <mat-option value="AUDITOR">Auditor</mat-option>
            </mat-select>
          </mat-form-field>
        </form>
      </mat-dialog-content>

      <mat-dialog-actions align="end">
        <button mat-button (click)="onCancel()">Cancel</button>
        <button
          mat-raised-button
          color="primary"
          [disabled]="form.invalid || submitting()"
          (click)="onSubmit()"
        >
          @if (submitting()) {
            <mat-spinner diameter="20" />
          } @else {
            Create User
          }
        </button>
      </mat-dialog-actions>
    } @else {
      <mat-dialog-content>
        <p class="success-message">
          User <strong>{{ createdName() }}</strong> created successfully.
        </p>
        <p class="password-label">Generated password (shown once):</p>
        <div class="password-box">
          <code>{{ generatedPassword() }}</code>
          <button mat-icon-button matTooltip="Copy password" (click)="copyPassword()">
            <mat-icon>content_copy</mat-icon>
          </button>
        </div>
      </mat-dialog-content>

      <mat-dialog-actions align="end">
        <button mat-raised-button color="primary" (click)="onDone()">Done</button>
      </mat-dialog-actions>
    }
  `,
  styles: [`
    .form-layout {
      display: flex;
      flex-direction: column;
      gap: 12px;
      min-width: 360px;
      padding-top: 8px;
    }

    .success-message {
      color: #4caf50;
      font-size: 15px;
      margin-bottom: 16px;
    }

    .password-label {
      color: var(--vault-text-secondary);
      font-size: 13px;
      margin-bottom: 8px;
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
export class CreateUserDialogComponent {
  private readonly api = inject(ApiService);
  private readonly toast = inject(ToastService);
  private readonly clipboard = inject(Clipboard);
  private readonly dialogRef = inject(MatDialogRef<CreateUserDialogComponent>);
  private readonly dialog = inject(MatDialog);
  private readonly fb = inject(FormBuilder);
  private readonly destroyRef = inject(DestroyRef);
  private discardPromptOpen = false;

  readonly submitting = signal(false);
  readonly generatedPassword = signal<string | null>(null);
  readonly createdName = signal('');

  readonly form = this.fb.nonNullable.group({
    displayName: ['', [Validators.required, Validators.minLength(3), Validators.maxLength(20)]],
    role: ['VAULT_MANAGER', Validators.required],
  });

  constructor() {
    this.dialogRef.backdropClick()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => void this.attemptClose());
    this.dialogRef.keydownEvents()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((event) => {
        if (event.key === 'Escape') {
          event.preventDefault();
          void this.attemptClose();
        }
      });
  }

  onCancel(): void {
    void this.attemptClose();
  }

  async onSubmit(): Promise<void> {
    if (this.form.invalid || this.submitting()) return;
    this.submitting.set(true);

    try {
      const { displayName, role } = this.form.getRawValue();
      const result = await firstValueFrom(
        this.api.post<CreateUserResponse>('/admin/users', { displayName, role }),
      );
      this.createdName.set(result.displayName);
      this.generatedPassword.set(result.generatedPassword);
    } catch {
      // Toast comes from the global error interceptor.
    } finally {
      this.submitting.set(false);
    }
  }

  copyPassword(): void {
    const pw = this.generatedPassword();
    if (pw) {
      this.clipboard.copy(pw);
      this.toast.success('Password copied to clipboard');
    }
  }

  onDone(): void {
    this.dialogRef.close(true);
  }

  private async attemptClose(): Promise<void> {
    if (this.submitting()) {
      return;
    }

    if (this.generatedPassword()) {
      if (this.discardPromptOpen) {
        return;
      }

      this.discardPromptOpen = true;
      try {
        const confirmed = await firstValueFrom(this.dialog.open(ConfirmDialogComponent, {
          width: '420px',
          data: {
            title: 'Close Password Dialog?',
            message: 'The generated password is only shown once. Close this dialog only if you have already copied it.',
            confirmLabel: 'Close Anyway',
            confirmColor: 'warn',
          } satisfies ConfirmDialogData,
        }).afterClosed());

        if (confirmed) {
          this.dialogRef.close(false);
        }
      } finally {
        this.discardPromptOpen = false;
      }
      return;
    }

    if (!this.form.dirty) {
      this.dialogRef.close(false);
      return;
    }

    if (this.discardPromptOpen) {
      return;
    }

    this.discardPromptOpen = true;
    try {
      const confirmed = await firstValueFrom(this.dialog.open(ConfirmDialogComponent, {
        width: '420px',
        data: {
          title: 'Discard User Form?',
          message: 'Unsaved user changes will be lost.',
          confirmLabel: 'Discard',
          confirmColor: 'warn',
        } satisfies ConfirmDialogData,
      }).afterClosed());

      if (confirmed) {
        this.dialogRef.close(false);
      }
    } finally {
      this.discardPromptOpen = false;
    }
  }
}
