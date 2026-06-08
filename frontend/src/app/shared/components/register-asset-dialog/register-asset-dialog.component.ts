import { Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { firstValueFrom } from 'rxjs';

import { ApiService } from '../../../core/services/api.service';
import { ToastService } from '../../../core/services/toast.service';
import { ConfirmDialogComponent, ConfirmDialogData } from '../confirm-dialog/confirm-dialog.component';
import { ASSET_CATEGORIES, HOME_LOCATIONS } from '../../models/asset-options';

interface CustodianOption {
  id: string;
  displayName: string;
}

@Component({
  selector: 'app-register-asset-dialog',
  standalone: true,
  imports: [
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatProgressSpinnerModule,
  ],
  template: `
    <h2 mat-dialog-title>Register New Asset</h2>
    <mat-dialog-content class="dialog-content">
      <form [formGroup]="form" class="form-layout">
        <mat-form-field appearance="outline">
          <mat-label>Asset Name</mat-label>
          <input matInput formControlName="name" maxlength="20" />
          <mat-hint align="end">{{ form.controls.name.value?.length || 0 }}/20</mat-hint>
        </mat-form-field>

        <mat-form-field appearance="outline">
          <mat-label>Category</mat-label>
          <mat-select formControlName="category">
            @for (category of categories; track category) {
              <mat-option [value]="category">{{ category }}</mat-option>
            }
          </mat-select>
        </mat-form-field>

        @if (showEstimatedValue()) {
          <mat-form-field appearance="outline">
            <mat-label>Estimated Value</mat-label>
            <input matInput type="number" formControlName="estimatedValue" min="0.01" step="0.01" />
            @if (form.controls.estimatedValue.hasError('required')) {
              <mat-error>Estimated Value is required for financial assets</mat-error>
            }
            @if (form.controls.estimatedValue.hasError('min')) {
              <mat-error>Estimated Value must be greater than zero</mat-error>
            }
          </mat-form-field>
        }

        <mat-form-field appearance="outline">
          <mat-label>Location</mat-label>
          <mat-select formControlName="homeLocation">
            @for (location of homeLocations; track location) {
              <mat-option [value]="location">{{ location }}</mat-option>
            }
          </mat-select>
        </mat-form-field>

        <mat-form-field appearance="outline">
          <mat-label>Assign to Custodian</mat-label>
          <mat-select formControlName="custodianId">
            <mat-option [value]="null">Unassigned</mat-option>
            @for (custodian of custodians(); track custodian.id) {
              <mat-option [value]="custodian.id">{{ custodian.displayName }}</mat-option>
            }
          </mat-select>
        </mat-form-field>

        <mat-form-field appearance="outline" class="field-full">
          <mat-label>Description</mat-label>
          <textarea matInput formControlName="description" rows="3" maxlength="200"></textarea>
          <mat-hint align="end">{{ form.controls.description.value?.length || 0 }}/200</mat-hint>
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
          Register
        }
      </button>
    </mat-dialog-actions>
  `,
  styles: [`
    .dialog-content {
      overflow: visible;
    }

    .form-layout {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: 14px 16px;
      width: 100%;
      max-width: 100%;
      min-width: 0;
      padding-top: 12px;
      align-items: start;
    }

    mat-form-field {
      width: 100%;
      min-width: 0;
    }

    .field-full {
      grid-column: 1 / -1;
    }

    @media (max-width: 720px) {
      .form-layout {
        grid-template-columns: 1fr;
        min-width: 0;
      }

      .field-full {
        grid-column: auto;
      }
    }
  `],
})
export class RegisterAssetDialogComponent implements OnInit {
  private readonly api = inject(ApiService);
  private readonly toast = inject(ToastService);
  private readonly dialogRef = inject(MatDialogRef<RegisterAssetDialogComponent>);
  private readonly dialog = inject(MatDialog);
  private readonly fb = inject(FormBuilder);
  private readonly destroyRef = inject(DestroyRef);
  private discardPromptOpen = false;

  readonly submitting = signal(false);
  readonly showEstimatedValue = signal(false);
  readonly custodians = signal<CustodianOption[]>([]);
  readonly categories = [...ASSET_CATEGORIES];
  readonly homeLocations = [...HOME_LOCATIONS];

  readonly form = this.fb.group({
    name: ['', [Validators.required, Validators.maxLength(20)]],
    description: ['', Validators.maxLength(200)],
    category: ['', Validators.required],
    estimatedValue: [null as number | null],
    homeLocation: ['', [Validators.required, Validators.maxLength(100)]],
    custodianId: [null as string | null],
  });

  async ngOnInit(): Promise<void> {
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

    this.form.controls.category.valueChanges
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((category) => this.syncEstimatedValue(category));
    this.syncEstimatedValue(this.form.controls.category.value);

    const list = await firstValueFrom(this.api.get<CustodianOption[]>('/transfers/custodians'));
    this.custodians.set(list);
  }

  onCancel(): void {
    void this.attemptClose();
  }

  async onSubmit(): Promise<void> {
    if (this.form.invalid || this.submitting()) return;
    this.submitting.set(true);

    try {
      await firstValueFrom(this.api.post('/assets', this.form.getRawValue()));
      this.toast.success('Asset registered successfully');
      this.dialogRef.close(true);
    } catch {
      // Toast comes from the global error interceptor.
    } finally {
      this.submitting.set(false);
    }
  }

  private syncEstimatedValue(category: string | null): void {
    const estimatedValueControl = this.form.controls.estimatedValue;
    const isFinancial = category === 'FINANCIAL';

    this.showEstimatedValue.set(isFinancial);

    if (isFinancial) {
      estimatedValueControl.setValidators([Validators.required, Validators.min(0.01)]);
    } else {
      estimatedValueControl.setValue(null);
      estimatedValueControl.clearValidators();
    }

    estimatedValueControl.updateValueAndValidity({ emitEvent: false });
  }

  private async attemptClose(): Promise<void> {
    if (this.submitting()) {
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
          title: 'Discard Asset Form?',
          message: 'Unsaved asset changes will be lost.',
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
