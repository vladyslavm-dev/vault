import { Component, inject, signal, OnInit } from '@angular/core';
import { MatDialogModule, MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { ReactiveFormsModule, FormBuilder, Validators } from '@angular/forms';
import { firstValueFrom } from 'rxjs';

import { ApiService } from '../../../core/services/api.service';

interface CustodianOption {
  id: string;
  displayName: string;
}

export interface TransferDialogData {
  asset: { id: string; name: string };
}

@Component({
  selector: 'app-transfer-dialog',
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
    <h2 mat-dialog-title>Transfer Asset</h2>
    <mat-dialog-content>
      <p class="asset-name">{{ data.asset.name }}</p>
      <form [formGroup]="form" class="form-layout">
        <mat-form-field appearance="outline">
          <mat-label>Transfer to</mat-label>
          <mat-select formControlName="toCustodianId">
            @for (c of custodians(); track c.id) {
              <mat-option [value]="c.id">{{ c.displayName }}</mat-option>
            }
          </mat-select>
          @if (form.controls.toCustodianId.hasError('required')) {
            <mat-error>Select a custodian</mat-error>
          }
        </mat-form-field>

        <mat-form-field appearance="outline">
          <mat-label>Notes (optional)</mat-label>
          <textarea matInput formControlName="notes" rows="3" maxlength="200"></textarea>
          <mat-hint align="end">{{ form.controls.notes.value.length || 0 }}/200</mat-hint>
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
          Transfer
        }
      </button>
    </mat-dialog-actions>
  `,
  styles: [`
    .asset-name {
      color: var(--vault-accent);
      font-weight: 500;
      font-size: 15px;
      margin-bottom: 16px;
    }
    .form-layout {
      display: flex;
      flex-direction: column;
      gap: 12px;
      min-width: 360px;
      padding-top: 6px;
    }
  `],
})
export class TransferDialogComponent implements OnInit {
  readonly data = inject<TransferDialogData>(MAT_DIALOG_DATA);
  private readonly api = inject(ApiService);
  private readonly dialogRef = inject(MatDialogRef<TransferDialogComponent>);
  private readonly fb = inject(FormBuilder);

  readonly submitting = signal(false);
  readonly custodians = signal<CustodianOption[]>([]);

  readonly form = this.fb.nonNullable.group({
    toCustodianId: ['', Validators.required],
    notes: [''],
  });

  async ngOnInit(): Promise<void> {
    const list = await firstValueFrom(
      this.api.get<CustodianOption[]>('/transfers/custodians'),
    );
    this.custodians.set(list);
  }

  onCancel(): void {
    this.dialogRef.close(false);
  }

  async onSubmit(): Promise<void> {
    if (this.form.invalid || this.submitting()) return;
    this.submitting.set(true);

    try {
      const { toCustodianId, notes } = this.form.getRawValue();
      await firstValueFrom(
        this.api.post('/transfers', {
          assetId: this.data.asset.id,
          toCustodianId,
          notes: notes || null,
        }),
      );
      this.dialogRef.close(true);
    } catch {
      // Toast comes from the global error interceptor.
    } finally {
      this.submitting.set(false);
    }
  }
}
