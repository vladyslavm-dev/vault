import { ComponentFixture, TestBed, fakeAsync, flushMicrotasks, tick } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { By } from '@angular/platform-browser';

import { AuditTrailComponent, AuditEntry } from './audit-trail.component';

const MOCK_ENTRIES: AuditEntry[] = [
  {
    id: 'e1',
    createdAt: new Date().toISOString(),
    assetId: 'asset-1',
    action: 'TRANSFER_INITIATED',
    details: 'Gold Bar -> Custodian 2_demo',
    userId: 'user-1',
    userName: 'Admin',
    previousHash: 'GENESIS',
    hash: 'abc123def456abc123def456abc123def456abc123def456abc123def456abcd',
    valid: true,
    workspaceId: 'ws-1',
  },
  {
    id: 'e2',
    createdAt: new Date().toISOString(),
    assetId: 'asset-1',
    action: 'DISPOSAL_REQUESTED',
    details: 'Gold Bar — Retention expired',
    userId: 'user-1',
    userName: 'Admin',
    previousHash: 'abc123def456abc123def456abc123def456abc123def456abc123def456abcd',
    hash: '0bc123def456abc123def456abc123def456abc123def456abc123def456abcd',
    valid: false,
    workspaceId: 'ws-1',
  },
];

describe('AuditTrailComponent', () => {
  let component: AuditTrailComponent;
  let fixture: ComponentFixture<AuditTrailComponent>;
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AuditTrailComponent, NoopAnimationsModule],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(AuditTrailComponent);
    component = fixture.componentInstance;
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('loads audit entries on init', fakeAsync(() => {
    fixture.detectChanges();
    const req = httpMock.expectOne((r) => r.url.includes('/audit'));
    req.flush({ content: MOCK_ENTRIES, totalElements: 2, totalPages: 1, number: 0, size: 10 });
    tick();

    expect(component.dataSource.data.length).toBe(2);
    expect(component.totalItems()).toBe(2);
  }));

  it('renders CTA and toolbar Verify Integrity affordances', fakeAsync(() => {
    fixture.detectChanges();
    httpMock.expectOne((r) => r.url.includes('/audit')).flush({ content: [], totalElements: 0, totalPages: 0, number: 0, size: 10 });
    tick();
    fixture.detectChanges();

    const buttons = fixture.debugElement.queryAll(By.css('button'));
    const verifyBtn = buttons.find((b) =>
      b.nativeElement.textContent.includes('Verify Integrity'),
    );
    expect(verifyBtn).toBeTruthy();

    const cta = fixture.debugElement.query(By.css('.verify-cta-link'));
    expect(cta).toBeTruthy();
    expect(cta.nativeElement.textContent.trim()).toBe('Verify Integrity');

    const infoText = fixture.debugElement.query(By.css('.info-card span')).nativeElement.textContent.replace(/\s+/g, ' ').trim();
    expect(infoText).toContain('legitimate audit entry was written first');
    expect(infoText).toContain('overwrote its stored hash');
    expect(infoText).toContain('Verify Integrity');
  }));

  it('toolbar button and CTA share the same verify handler path', fakeAsync(() => {
    fixture.detectChanges();
    httpMock.expectOne((r) => r.url.includes('/audit')).flush({ content: [], totalElements: 0, totalPages: 0, number: 0, size: 10 });
    tick();
    fixture.detectChanges();

    const verifySpy = spyOn(component, 'verifyIntegrity').and.returnValue(Promise.resolve());
    const verifyBtn = fixture.debugElement.query(By.css('.verify-integrity-button'));
    const cta = fixture.debugElement.query(By.css('.verify-cta-link'));

    verifyBtn.triggerEventHandler('click');
    flushMicrotasks();
    cta.triggerEventHandler('click', new MouseEvent('click'));
    tick(2700);

    expect(verifySpy).toHaveBeenCalledTimes(2);
  }));

  it('clicking Verify Integrity CTA while verifying does not click toolbar button', fakeAsync(() => {
    fixture.detectChanges();
    httpMock.expectOne((r) => r.url.includes('/audit')).flush({ content: [], totalElements: 0, totalPages: 0, number: 0, size: 10 });
    tick();
    fixture.detectChanges();

    component.verifying.set(true);
    fixture.detectChanges();

    const verifySpy = spyOn(component, 'verifyIntegrity').and.returnValue(Promise.resolve());
    const cta = fixture.debugElement.query(By.css('.verify-cta-link'));

    cta.triggerEventHandler('click', new MouseEvent('click'));
    tick(2700);

    expect(verifySpy).not.toHaveBeenCalled();
  }));

  it('guided click applies hover/press classes then cleans up', fakeAsync(() => {
    fixture.detectChanges();
    httpMock.expectOne((r) => r.url.includes('/audit')).flush({ content: [], totalElements: 0, totalPages: 0, number: 0, size: 10 });
    tick();
    fixture.detectChanges();

    spyOn<any>(component, 'nextFrame').and.returnValue(Promise.resolve());
    spyOn(component, 'verifyIntegrity').and.returnValue(Promise.resolve());
    const cta = fixture.debugElement.query(By.css('.verify-cta-link'));
    const verifyBtn = fixture.debugElement.query(By.css('.verify-integrity-button')).nativeElement as HTMLButtonElement;

    cta.triggerEventHandler('click', new MouseEvent('click'));
    flushMicrotasks();
    tick(1200);
    flushMicrotasks();
    expect(verifyBtn.classList.contains('verify-demo-hover')).toBeTrue();

    tick(500);
    flushMicrotasks();
    expect(verifyBtn.classList.contains('verify-demo-press')).toBeTrue();

    tick(250);
    flushMicrotasks();
    expect(verifyBtn.classList.contains('verify-demo-press')).toBeFalse();

    tick(500);
    flushMicrotasks();
    expect(verifyBtn.classList.contains('verify-demo-hover')).toBeFalse();
    expect(component.guidedCursorVisible()).toBeFalse();
  }));

  it('keydown Enter/Space on CTA triggers guided click path', fakeAsync(() => {
    fixture.detectChanges();
    httpMock.expectOne((r) => r.url.includes('/audit')).flush({ content: [], totalElements: 0, totalPages: 0, number: 0, size: 10 });
    tick();
    fixture.detectChanges();

    const verifySpy = spyOn(component, 'verifyIntegrity').and.returnValue(Promise.resolve());
    const cta = fixture.debugElement.query(By.css('.verify-cta-link')).nativeElement as HTMLElement;
    cta.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    tick(2700);
    cta.dispatchEvent(new KeyboardEvent('keydown', { key: ' ' }));
    tick(2700);

    expect(verifySpy).toHaveBeenCalledTimes(2);
  }));

  it('toggles hash-chain-viewer visibility via showChainViewer signal', fakeAsync(() => {
    fixture.detectChanges();
    httpMock.expectOne((r) => r.url.includes('/audit')).flush({ content: MOCK_ENTRIES, totalElements: 2, totalPages: 1, number: 0, size: 10 });
    tick();

    component.showChainViewer.set(true);
    fixture.detectChanges();

    const visibleViewer = fixture.debugElement.query(By.css('app-hash-chain-viewer'));
    expect(visibleViewer).toBeTruthy();

    component.showChainViewer.set(false);
    fixture.detectChanges();

    const hiddenViewer = fixture.debugElement.query(By.css('app-hash-chain-viewer'));
    expect(hiddenViewer).toBeFalsy();
  }));

  it('truncateHash shortens long hashes', () => {
    expect(component.truncateHash('abcdefghijklmnopqrstuvwxyz')).toBe(
      'abcdefgh...stuvwxyz',
    );
  });

  it('truncateHash preserves short hashes', () => {
    expect(component.truncateHash('short')).toBe('short');
  });

  it('verifyIntegrity calls the API and updates integrityResult', fakeAsync(() => {
    fixture.detectChanges();
    httpMock.expectOne((r) => r.url.includes('/audit')).flush({ content: [], totalElements: 0, totalPages: 0, number: 0, size: 10 });
    tick();

    component.verifyIntegrity();

    const req = httpMock.expectOne((r) => r.url.includes('/audit/verify'));
    req.flush({ valid: true, totalEntries: 5, brokenLinks: 0, brokenEntryIds: [] });
    tick();

    expect(component.integrityResult()).toEqual({
      valid: true,
      totalEntries: 5,
      brokenLinks: 0,
      brokenEntryIds: [],
    });
    expect(component.verifying()).toBeFalse();
  }));

  it('verifyIntegrity highlights the broken row immediately when it is already on the current page', fakeAsync(() => {
    fixture.detectChanges();
    httpMock.expectOne((r) => r.url.endsWith('/audit')).flush({
      content: MOCK_ENTRIES,
      totalElements: 2,
      totalPages: 1,
      number: 0,
      size: 25,
    });
    tick();
    fixture.detectChanges();

    const applyFocusSpy = spyOn<any>(component, 'applyGlassFocus');

    component.verifyIntegrity();

    const verifyReq = httpMock.expectOne((r) => r.url.endsWith('/audit/verify'));
    verifyReq.flush({ valid: false, totalEntries: 2, brokenLinks: 1, brokenEntryIds: ['e2'] });
    flushMicrotasks();
    fixture.detectChanges();

    httpMock.expectNone((r) => r.url.includes('/page-position'));
    expect(component.focusedEntryId()).toBe('e2');
    expect(applyFocusSpy).toHaveBeenCalledTimes(1);
    expect((applyFocusSpy.calls.mostRecent().args[0] as HTMLElement).getAttribute('data-entry-id')).toBe('e2');
  }));

  it('verifyIntegrity moves to the broken row page when the broken entry is off-page', fakeAsync(() => {
    fixture.detectChanges();
    httpMock.expectOne((r) => r.url.endsWith('/audit')).flush({
      content: [MOCK_ENTRIES[0]],
      totalElements: 26,
      totalPages: 2,
      number: 0,
      size: 25,
    });
    tick();
    fixture.detectChanges();

    const applyFocusSpy = spyOn<any>(component, 'applyGlassFocus');

    component.verifyIntegrity();

    const verifyReq = httpMock.expectOne((r) => r.url.endsWith('/audit/verify'));
    verifyReq.flush({ valid: false, totalEntries: 26, brokenLinks: 1, brokenEntryIds: ['e2'] });
    flushMicrotasks();

    const pageReq = httpMock.expectOne((r) => r.url.endsWith('/audit/e2/page-position'));
    pageReq.flush({ page: 1 });
    flushMicrotasks();

    const reloadReq = httpMock.expectOne((r) => r.url.endsWith('/audit') && r.params.get('page') === '1');
    reloadReq.flush({
      content: [MOCK_ENTRIES[1]],
      totalElements: 26,
      totalPages: 2,
      number: 1,
      size: 25,
    });
    flushMicrotasks();
    fixture.detectChanges();
    tick(100);
    fixture.detectChanges();

    expect(component.paginator.pageIndex).toBe(1);
    expect(component.focusedEntryId()).toBe('e2');
    expect(component.dataSource.data.map((row) => row.id)).toEqual(['e2']);
    expect(applyFocusSpy).toHaveBeenCalledTimes(1);
    expect((applyFocusSpy.calls.mostRecent().args[0] as HTMLElement).getAttribute('data-entry-id')).toBe('e2');
  }));
});
