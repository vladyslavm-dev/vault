import { Component, inject, signal } from '@angular/core';
import { MatDialogRef, MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Clipboard } from '@angular/cdk/clipboard';
import { FormsModule } from '@angular/forms';

import { CsvExportService, CsvColumn } from '../../../core/services/csv-export.service';
import { ToastService } from '../../../core/services/toast.service';

export interface ExportDialogData {
  title: string;
  filename: string;
  columns: CsvColumn[];
  data: object[];
}

@Component({
  selector: 'app-export-dialog',
  standalone: true,
  imports: [
    MatDialogModule, MatButtonModule, MatIconModule,
    MatFormFieldModule, MatInputModule, MatTooltipModule,
    FormsModule,
  ],
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content>
      <p class="export-info">
        Encrypted ZIP with CSV ({{ data.data.length }} rows). Generated locally in your browser.
        Use 7-Zip or WinRAR to extract.
      </p>

      <div class="password-section">
        <mat-form-field appearance="outline" class="password-field">
          <mat-label>ZIP Password</mat-label>
          <input matInput [type]="showPassword() ? 'text' : 'password'"
                 [(ngModel)]="password" />
          <button mat-icon-button matSuffix (click)="showPassword.set(!showPassword())"
                  matTooltip="Toggle visibility">
            <mat-icon>{{ showPassword() ? 'visibility_off' : 'visibility' }}</mat-icon>
          </button>
        </mat-form-field>

        <div class="password-actions">
          <button mat-stroked-button (click)="regenerate()" matTooltip="Generate new password">
            <mat-icon>refresh</mat-icon>
          </button>
          <button mat-stroked-button (click)="copyPassword()" matTooltip="Copy password">
            <mat-icon>content_copy</mat-icon>
          </button>
        </div>
      </div>
    </mat-dialog-content>

    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close>Cancel</button>
      <button mat-raised-button color="primary"
              [disabled]="!password || exporting()"
              (click)="onExport()">
        <mat-icon>download</mat-icon>
        Export
      </button>
    </mat-dialog-actions>
  `,
  styles: [`
    .export-info {
      color: var(--vault-text-secondary);
      font-size: 13px;
      margin-bottom: 16px;
      line-height: 1.5;
    }

    .password-section {
      display: flex;
      gap: 8px;
      align-items: flex-start;
    }

    .password-field {
      flex: 1;
    }

    .password-actions {
      display: flex;
      gap: 4px;
      padding-top: 4px;
    }
  `],
})
export class ExportDialogComponent {
  readonly data = inject<ExportDialogData>(MAT_DIALOG_DATA);
  private readonly csvExport = inject(CsvExportService);
  private readonly clipboard = inject(Clipboard);
  private readonly toast = inject(ToastService);
  private readonly dialogRef = inject(MatDialogRef<ExportDialogComponent>);

  password = this.csvExport.generatePassword();
  readonly showPassword = signal(true);
  readonly exporting = signal(false);

  regenerate(): void {
    this.password = this.csvExport.generatePassword();
  }

  copyPassword(): void {
    if (this.password) {
      this.clipboard.copy(this.password);
      this.toast.success('Password copied to clipboard');
    }
  }

  async onExport(): Promise<void> {
    this.exporting.set(true);
    try {
      const csv = this.csvExport.generateCsv(this.data.columns, this.data.data);
      await this.csvExport.downloadAsProtectedZip(csv, this.data.filename, this.password);
      this.toast.success('Export downloaded');
      this.dialogRef.close(true);
    } catch {
      this.toast.error('Export failed');
    } finally {
      this.exporting.set(false);
    }
  }
}
