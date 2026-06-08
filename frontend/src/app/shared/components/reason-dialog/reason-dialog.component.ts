import { Component, inject, signal } from '@angular/core';
import { MatDialogModule, MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { ReactiveFormsModule, FormBuilder, Validators } from '@angular/forms';

export interface ReasonDialogData {
  title: string;
  presets: string[];
  confirmLabel: string;
  confirmColor: 'primary' | 'warn';
}

@Component({
  selector: 'app-reason-dialog',
  standalone: true,
  imports: [
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
  ],
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content>
      <div class="form-layout">
        <mat-form-field appearance="outline">
          <mat-label>Reason</mat-label>
          <mat-select [formControl]="presetControl" (selectionChange)="onPresetChange($event.value)">
            @for (p of data.presets; track p) {
              <mat-option [value]="p">{{ p }}</mat-option>
            }
            <mat-option value="OTHER">Other (specify)</mat-option>
          </mat-select>
        </mat-form-field>

        @if (showCustom()) {
          <mat-form-field appearance="outline">
            <mat-label>Custom reason</mat-label>
            <textarea matInput [formControl]="customControl" rows="3" maxlength="200"></textarea>
            <mat-hint align="end">{{ customControl.value?.length || 0 }}/200</mat-hint>
            @if (customControl.hasError('required')) {
              <mat-error>Please provide a reason</mat-error>
            }
          </mat-form-field>
        }
      </div>
    </mat-dialog-content>

    <mat-dialog-actions align="end">
      <button mat-button (click)="onCancel()">Cancel</button>
      <button
        mat-raised-button
        [color]="data.confirmColor"
        [disabled]="!isValid()"
        (click)="onConfirm()"
      >
        {{ data.confirmLabel }}
      </button>
    </mat-dialog-actions>
  `,
  styles: [`
    .form-layout {
      display: flex;
      flex-direction: column;
      gap: 12px;
      min-width: 360px;
      padding-top: 4px;
      overflow: visible;
    }
  `],
})
export class ReasonDialogComponent {
  readonly data = inject<ReasonDialogData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject(MatDialogRef<ReasonDialogComponent>);
  private readonly fb = inject(FormBuilder);

  readonly presetControl = this.fb.control('', Validators.required);
  readonly customControl = this.fb.control('', [Validators.required, Validators.maxLength(200)]);
  readonly showCustom = signal(false);

  onPresetChange(value: string): void {
    this.showCustom.set(value === 'OTHER');
    if (value !== 'OTHER') {
      this.customControl.reset();
    }
  }

  isValid(): boolean {
    if (!this.presetControl.value) return false;
    if (this.presetControl.value === 'OTHER') return this.customControl.valid;
    return true;
  }

  onCancel(): void {
    this.dialogRef.close(null);
  }

  onConfirm(): void {
    const reason = this.presetControl.value === 'OTHER'
      ? this.customControl.value!
      : this.presetControl.value!;
    this.dialogRef.close(reason);
  }
}
