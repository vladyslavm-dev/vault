import { TestBed } from '@angular/core/testing';
import { BlobReader, ZipWriter } from '@zip.js/zip.js';

import { CsvExportService } from './csv-export.service';

describe('CsvExportService', () => {
  let service: CsvExportService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [CsvExportService],
    });

    service = TestBed.inject(CsvExportService);
  });

  it('generates CSV rows with escaping and null-safe values', () => {
    const csv = service.generateCsv(
      [
        { key: 'name', label: 'Asset Name' },
        { key: 'notes', label: 'Notes' },
      ],
      [
        { name: 'Gold, Bar', notes: 'Line 1\nLine 2' },
        { name: 'Quote "Test"', notes: null },
      ],
    );

    expect(csv).toBe([
      'Asset Name,Notes',
      '"Gold, Bar","Line 1\nLine 2"',
      '"Quote ""Test""",',
    ].join('\r\n'));
  });

  it('downloads a password-protected zip and revokes the object URL', async () => {
    const blob = new Blob(['zip'], { type: 'application/zip' });
    const addSpy = spyOn(ZipWriter.prototype, 'add').and.resolveTo();
    const closeSpy = spyOn(ZipWriter.prototype, 'close').and.resolveTo(blob);
    const createUrlSpy = spyOn(URL, 'createObjectURL').and.returnValue('blob:zip');
    const revokeUrlSpy = spyOn(URL, 'revokeObjectURL');
    const anchor = document.createElement('a');
    const clickSpy = spyOn(anchor, 'click');
    const createElementSpy = spyOn(document, 'createElement').and.callFake(((tagName: string) => {
      if (tagName === 'a') {
        return anchor;
      }
      return document.createElement(tagName);
    }) as typeof document.createElement);

    await service.downloadAsProtectedZip('name,value\r\nGold,1000', 'vault.csv', 'secret');

    expect(addSpy).toHaveBeenCalledWith('vault.csv', jasmine.any(BlobReader));
    expect(closeSpy).toHaveBeenCalled();
    expect(createUrlSpy).toHaveBeenCalledWith(blob);
    expect(anchor.download).toBe('vault.zip');
    expect(anchor.href).toBe('blob:zip');
    expect(clickSpy).toHaveBeenCalled();
    expect(revokeUrlSpy).toHaveBeenCalledWith('blob:zip');
    expect(createElementSpy).toHaveBeenCalledWith('a');
  });

  it('generates passwords from the allowed character set', () => {
    spyOn(window.crypto, 'getRandomValues').and.callFake(<T extends ArrayBufferView | null>(values: T): T => {
      if (values instanceof Uint32Array) {
        values.set([0, 1, 2, 3, 4, 5]);
      }
      return values;
    });

    const password = service.generatePassword(6);

    expect(password).toBe('ABCDEF');
    expect(password).toMatch(/^[ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789!@#$]+$/);
  });
});
