import { Injectable } from '@angular/core';
import { BlobWriter, BlobReader, ZipWriter } from '@zip.js/zip.js';

export interface CsvColumn {
  key: string;
  label: string;
}

@Injectable({ providedIn: 'root' })
export class CsvExportService {

  generateCsv(columns: CsvColumn[], data: object[]): string {
    const header = columns.map(c => this.escape(c.label)).join(',');
    const rows = data.map(row =>
      columns.map(c => {
        const record = row as Record<string, unknown>;
        return this.escape(String(record[c.key] ?? ''));
      }).join(','),
    );
    return [header, ...rows].join('\r\n');
  }

  async downloadAsProtectedZip(csv: string, filename: string, password: string): Promise<void> {
    const zipFilename = filename.replace(/\.csv$/, '') + '.zip';
    const csvBlob = new Blob([csv], { type: 'text/csv;charset=utf-8' });
    const blobWriter = new BlobWriter('application/zip');
    const writer = new ZipWriter(blobWriter, { password });
    await writer.add(filename, new BlobReader(csvBlob));
    const blob = await writer.close();

    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = zipFilename;
    a.click();
    URL.revokeObjectURL(url);
  }

  generatePassword(length = 16): string {
    const chars = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789!@#$';
    const values = crypto.getRandomValues(new Uint32Array(length));
    return Array.from(values, v => chars[v % chars.length]).join('');
  }

  private escape(value: string): string {
    if (value.includes(',') || value.includes('"') || value.includes('\n')) {
      return `"${value.replace(/"/g, '""')}"`;
    }
    return value;
  }
}
