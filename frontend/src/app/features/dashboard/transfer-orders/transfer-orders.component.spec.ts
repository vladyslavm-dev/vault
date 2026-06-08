import { ComponentFixture, TestBed, fakeAsync, flushMicrotasks, tick } from '@angular/core/testing';
import { convertToParamMap, provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';

import { TransferOrdersComponent } from './transfer-orders.component';
import { AuthStore } from '../../../core/store/auth.store';

describe('TransferOrdersComponent', () => {
  let fixture: ComponentFixture<TransferOrdersComponent>;
  let component: TransferOrdersComponent;
  let httpMock: HttpTestingController;
  let authStore: any;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [TransferOrdersComponent, NoopAnimationsModule],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
    authStore = TestBed.inject(AuthStore);
  });

  afterEach(() => {
    authStore.clearUser();
    httpMock.verify();
  });

  function createWithCustodian(): void {
    authStore.setUser({
      id: 'custodian-1',
      email: 'custodian@test.local',
      role: 'CUSTODIAN',
      workspaceId: 'ws-1',
      displayName: 'Custodian',
      workspaceExpiresAt: new Date(Date.now() + 60 * 60 * 1000).toISOString(),
    });

    fixture = TestBed.createComponent(TransferOrdersComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  function flushInitialTransfers(): void {
    httpMock.expectOne((r) => r.url.includes('/transfers')).flush([]);
    tick();
  }

  it('does not force reload when only focusTick changes for the same transfer', fakeAsync(() => {
    createWithCustodian();
    flushInitialTransfers();

    const cmp = component as any;
    cmp.dataSource.data = [{
      id: 'transfer-1',
      assetId: 'asset-1',
      assetName: 'Gold Bar',
      fromCustodianId: 'custodian-1',
      fromCustodianName: 'Custodian 1',
      toCustodianId: 'custodian-2',
      toCustodianName: 'Custodian 2',
      status: 'PENDING',
      notes: null,
      createdAt: new Date().toISOString(),
      resolvedAt: null,
    }];
    component.selectedStatus.set('PENDING');
    component.focusStore.setIntent({ id: 'transfer-1', tick: '100', target: 'TRANSFER' });

    const changed = cmp.applyRouteParams(
      convertToParamMap({ status: 'PENDING', focus: 'transfer-1', focusTick: '101' }),
    );

    expect(changed).toBeFalse();
    expect(component.focusStore.pendingId()).toBe('transfer-1');
    expect(component.focusStore.pendingTick()).toBe('101');
  }));

  it('toggles notification-focus-active class only while glow is active', fakeAsync(() => {
    createWithCustodian();
    flushInitialTransfers();

    component.dataSource.data = [{
      id: 'transfer-1',
      assetId: 'asset-1',
      assetName: 'Gold Bar',
      fromCustodianId: 'custodian-1',
      fromCustodianName: 'Custodian 1',
      toCustodianId: 'custodian-2',
      toCustodianName: 'Custodian 2',
      status: 'PENDING',
      notes: null,
      createdAt: new Date().toISOString(),
      resolvedAt: null,
    }];
    fixture.detectChanges();

    const table: HTMLElement = fixture.nativeElement.querySelector('table.mat-mdc-table');
    expect(table.classList.contains('notification-focus-active')).toBeFalse();

    component.focusStore.activateGlow('transfer-1');
    tick(0);
    fixture.detectChanges();
    expect(table.classList.contains('notification-focus-active')).toBeTrue();

    component.focusStore.clearGlow();
    fixture.detectChanges();
    expect(table.classList.contains('notification-focus-active')).toBeFalse();
  }));

  it('queries transfer page-position endpoint for cross-page focus', fakeAsync(() => {
    createWithCustodian();
    flushInitialTransfers();

    const cmp = component as any;
    cmp.paginator = { pageSize: 25, pageIndex: 0 };

    let page: number | null = null;
    cmp.findFocusedTransferPage('transfer-1', 'createdAt', 'desc', 25)
      .then((value: number | null) => (page = value));

    const req = httpMock.expectOne((r) => r.url.includes('/transfers/transfer-1/page-position'));
    expect(req.request.params.get('status')).toBe('PENDING');
    expect(req.request.params.get('sortBy')).toBe('createdAt');
    expect(req.request.params.get('sortDir')).toBe('desc');
    expect(req.request.params.get('size')).toBe('25');
    req.flush({ page: 2, indexOnPage: 0, totalItems: 3 });

    flushMicrotasks();
    expect(page).not.toBeNull();
    if (page !== null) {
      expect(page).toBe(2);
    }
  }));

  it('returns null when transfer page-position resolve fails', fakeAsync(() => {
    createWithCustodian();
    flushInitialTransfers();

    const cmp = component as any;
    let page: number | null = 1;
    cmp.findFocusedTransferPage('missing-transfer', 'createdAt', 'desc', 25)
      .then((value: number | null) => (page = value));

    const req = httpMock.expectOne((r) => r.url.includes('/transfers/missing-transfer/page-position'));
    req.flush({ message: 'Not found' }, { status: 404, statusText: 'Not Found' });

    flushMicrotasks();
    expect(page).toBeNull();
  }));

  it('renders accept and reject buttons only for incoming pending transfers', fakeAsync(() => {
    createWithCustodian();
    flushInitialTransfers();

    component.dataSource.data = [
      {
        id: 'transfer-1',
        assetId: 'asset-1',
        assetName: 'Gold Bar',
        fromCustodianId: 'custodian-2',
        fromCustodianName: 'Custodian 2',
        toCustodianId: 'custodian-1',
        toCustodianName: 'Custodian 1',
        status: 'PENDING',
        notes: null,
        createdAt: new Date().toISOString(),
        resolvedAt: null,
      },
      {
        id: 'transfer-2',
        assetId: 'asset-2',
        assetName: 'Tape Case',
        fromCustodianId: 'custodian-1',
        fromCustodianName: 'Custodian 1',
        toCustodianId: 'custodian-2',
        toCustodianName: 'Custodian 2',
        status: 'PENDING',
        notes: null,
        createdAt: new Date().toISOString(),
        resolvedAt: null,
      },
      {
        id: 'transfer-3',
        assetId: 'asset-3',
        assetName: 'Badge Set',
        fromCustodianId: 'custodian-2',
        fromCustodianName: 'Custodian 2',
        toCustodianId: 'custodian-1',
        toCustodianName: 'Custodian 1',
        status: 'APPROVED',
        notes: null,
        createdAt: new Date().toISOString(),
        resolvedAt: new Date().toISOString(),
      },
    ];
    fixture.detectChanges();

    const actionButtons = fixture.nativeElement.querySelectorAll('td.mat-mdc-cell button[mat-icon-button]');
    expect(actionButtons.length).toBe(2);
  }));

  it('accepts a transfer, reloads the table, and plays the transfer cue', fakeAsync(() => {
    createWithCustodian();
    flushInitialTransfers();

    const soundSpy = spyOn((component as any).sound, 'playTransferSound');
    const toastSpy = spyOn((component as any).toast, 'success');
    const transfer = {
      id: 'transfer-1',
      assetId: 'asset-1',
      assetName: 'Gold Bar',
      fromCustodianId: 'custodian-2',
      fromCustodianName: 'Custodian 2',
      toCustodianId: 'custodian-1',
      toCustodianName: 'Custodian 1',
      status: 'PENDING',
      notes: null,
      createdAt: new Date().toISOString(),
      resolvedAt: null,
    };

    void component.accept(transfer);
    flushMicrotasks();

    httpMock.expectOne((r) => r.url.includes('/transfers/transfer-1/accept')).flush({});
    flushMicrotasks();
    httpMock.expectOne((r) => r.url.includes('/transfers')).flush([]);
    tick();

    expect(soundSpy).toHaveBeenCalled();
    expect(toastSpy).toHaveBeenCalledWith('Transfer accepted: Gold Bar');
  }));
});
