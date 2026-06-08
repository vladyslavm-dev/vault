import { ComponentFixture, TestBed, fakeAsync, flushMicrotasks, tick } from '@angular/core/testing';
import { convertToParamMap, provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { By } from '@angular/platform-browser';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';

import { ApprovalQueueComponent } from './approval-queue.component';
import { ApiService } from '../../../core/services/api.service';
import { AuthStore } from '../../../core/store/auth.store';

describe('ApprovalQueueComponent', () => {
  let component: ApprovalQueueComponent;
  let fixture: ComponentFixture<ApprovalQueueComponent>;
  let httpMock: HttpTestingController;
  let authStore: any;
  let dialog: MatDialog;
  let api: ApiService;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ApprovalQueueComponent, NoopAnimationsModule],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    authStore = TestBed.inject(AuthStore);
    httpMock = TestBed.inject(HttpTestingController);
    dialog = TestBed.inject(MatDialog);
    api = TestBed.inject(ApiService);
  });

  afterEach(() => {
    authStore.clearUser();
    httpMock.verify();
  });

  function createWithRole(role: 'VAULT_MANAGER' | 'AUDITOR'): void {
    authStore.setUser({
      id: role === 'VAULT_MANAGER' ? 'vm-1' : 'auditor-1',
      email: `${role.toLowerCase()}@demo.local`,
      role,
      workspaceId: 'ws-1',
      displayName: role,
      workspaceExpiresAt: new Date(Date.now() + 60 * 60 * 1000).toISOString(),
    });

    fixture = TestBed.createComponent(ApprovalQueueComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  it('loads VM default view from /approvals/issues', fakeAsync(() => {
    createWithRole('VAULT_MANAGER');

    const req = httpMock.expectOne((r) => r.url.includes('/approvals/issues'));
    req.flush([]);
    tick();
    fixture.detectChanges();

    expect(component.selectedView()).toBe('issues');
    expect(component.selectedFilter()).toBe('ALL');
    expect(fixture.nativeElement.querySelectorAll('mat-form-field').length).toBe(1);
  }));

  it('registers focus anchors for rendered VM issue rows', fakeAsync(() => {
    createWithRole('VAULT_MANAGER');

    httpMock.expectOne((r) => r.url.includes('/approvals/issues')).flush([
      {
        assetId: 'asset-1',
        assetName: 'Gold Bar',
        reason: 'Broken seal',
        reportedEntryId: 'entry-1',
        reportedAction: 'ISSUE_REPORTED',
        reportedById: 'custodian-1',
        reportedByName: 'Custodian',
        assetStatus: 'ISSUE_REPORTED',
        reportedAt: new Date().toISOString(),
      },
    ]);
    tick();
    fixture.detectChanges();

    expect(component.focusStore.anchorVersion()).toBeGreaterThan(0);
    expect(component.focusStore.findAnchor('asset-1')).not.toBeNull();
  }));

  it('renders check_circle then cancel for VM issue actions', fakeAsync(() => {
    createWithRole('VAULT_MANAGER');

    httpMock.expectOne((r) => r.url.includes('/approvals/issues')).flush([
      {
        assetId: 'asset-1',
        assetName: 'Gold Bar',
        reason: 'Broken seal',
        reportedEntryId: 'entry-1',
        reportedAction: 'ISSUE_REPORTED',
        reportedById: 'custodian-1',
        reportedByName: 'Custodian',
        assetStatus: 'ISSUE_REPORTED',
        reportedAt: new Date().toISOString(),
      },
    ]);
    tick();
    fixture.detectChanges();

    const icons = fixture.debugElement.queryAll(By.css('td.mat-mdc-cell button mat-icon'))
      .map((debugEl) => debugEl.nativeElement.textContent.trim());

    expect(icons).toEqual(['check_circle', 'cancel']);
    expect(icons).not.toContain('delete_forever');
  }));

  it('rejects VM issue rows without opening the reason dialog', fakeAsync(() => {
    createWithRole('VAULT_MANAGER');
    httpMock.expectOne((r) => r.url.includes('/approvals/issues')).flush([]);
    tick();

    const dialogSpy = spyOn(dialog, 'open');
    const putSpy = spyOn(api, 'put').and.returnValue(of({}));

    void component.rejectIssue({
      assetId: 'asset-1',
      assetName: 'Gold Bar',
      reason: 'Broken seal',
      reportedEntryId: 'entry-1',
      reportedAction: 'ISSUE_REPORTED',
      reportedById: 'custodian-1',
      reportedByName: 'Custodian',
      assetStatus: 'ISSUE_REPORTED',
      reportedAt: new Date().toISOString(),
    });
    flushMicrotasks();
    expect(putSpy).toHaveBeenCalledWith('/approvals/issues/asset-1/reject', {});

    httpMock.expectOne((r) => r.url.includes('/approvals/issues')).flush([]);
    tick();

    expect(dialogSpy).not.toHaveBeenCalled();
  }));

  it('keeps the disposal reason dialog for VM issue acceptance', fakeAsync(() => {
    createWithRole('VAULT_MANAGER');
    httpMock.expectOne((r) => r.url.includes('/approvals/issues')).flush([]);
    tick();

    spyOn(dialog, 'open').and.returnValue({
      afterClosed: () => of('Failed inspection'),
    } as any);
    const postSpy = spyOn(api, 'post').and.returnValue(of({}));

    void component.requestDisposal('asset-1', 'Gold Bar');
    flushMicrotasks();
    expect(postSpy).toHaveBeenCalledWith('/approvals/issues/asset-1/request-disposal', { reason: 'Failed inspection' });

    httpMock.expectOne((r) => r.url.includes('/approvals/issues')).flush([]);
    tick();
  }));

  it('toggles notification-focus-active class only while glow is active', fakeAsync(() => {
    createWithRole('VAULT_MANAGER');
    httpMock.expectOne((r) => r.url.includes('/approvals/issues')).flush([
      {
        assetId: 'asset-1',
        assetName: 'Gold Bar',
        reason: 'Broken seal',
        reportedEntryId: 'entry-1',
        reportedAction: 'ISSUE_REPORTED',
        reportedById: 'custodian-1',
        reportedByName: 'Custodian',
        assetStatus: 'ISSUE_REPORTED',
        reportedAt: new Date().toISOString(),
      },
    ]);
    tick();
    fixture.detectChanges();

    const table: HTMLElement = fixture.nativeElement.querySelector('table.mat-mdc-table');
    expect(table.classList.contains('notification-focus-active')).toBeFalse();

    component.focusStore.activateGlow('asset-1');
    tick(0);
    fixture.detectChanges();
    expect(table.classList.contains('notification-focus-active')).toBeTrue();

    component.focusStore.clearGlow();
    fixture.detectChanges();
    expect(table.classList.contains('notification-focus-active')).toBeFalse();
  }));

  it('tracks focusTick changes without forcing a VM reload for same focus id', fakeAsync(() => {
    createWithRole('VAULT_MANAGER');
    httpMock.expectOne((r) => r.url.includes('/approvals/issues')).flush([]);
    tick();

    const cmp = component as any;
    cmp.dataSource.data = [{
      assetId: 'asset-1',
      assetName: 'Gold Bar',
      reason: 'Broken seal',
      reportedEntryId: 'entry-1',
      reportedAction: 'ISSUE_REPORTED',
      reportedById: 'custodian-1',
      reportedByName: 'Custodian',
      assetStatus: 'ISSUE_REPORTED',
      reportedAt: new Date().toISOString(),
    }];
    component.selectedView.set('issues');
    component.selectedFilter.set('ALL');
    component.focusStore.setIntent({ id: 'asset-1', tick: '100', target: 'APPROVAL' });

    const changed = cmp.applyRouteParams(
      convertToParamMap({ view: 'issues', focus: 'asset-1', focusTick: '101' }),
    );

    expect(changed).toBeFalse();
    expect(component.focusStore.pendingTick()).toBe('101');
  }));

  it('tracks focusTick changes without forcing an auditor reload for same focus id', fakeAsync(() => {
    createWithRole('AUDITOR');
    httpMock.expectOne((r) => r.url.includes('/approvals/pending')).flush([]);
    tick();

    const cmp = component as any;
    cmp.dataSource.data = [{
      id: 'approval-1',
      assetId: 'asset-1',
      assetName: 'Gold Bar',
      type: 'DISPOSAL',
      details: 'Dispose',
      status: 'PENDING',
      initiatorId: 'vm-1',
      initiatorName: 'Vault Manager',
      approverId: null,
      approverName: null,
      rejectionReason: null,
      workspaceId: 'ws-1',
      createdAt: new Date().toISOString(),
      resolvedAt: null,
    }];
    component.selectedFilter.set('PENDING');
    component.focusStore.setIntent({ id: 'approval-1', tick: '10', target: 'APPROVAL' });

    const changed = cmp.applyRouteParams(
      convertToParamMap({ status: 'PENDING', focus: 'approval-1', focusTick: '11' }),
    );

    expect(changed).toBeFalse();
    expect(component.focusStore.pendingTick()).toBe('11');
  }));

  it('uses VM page-position endpoint for cross-page focus routing', fakeAsync(() => {
    createWithRole('VAULT_MANAGER');
    httpMock.expectOne((r) => r.url.includes('/approvals/issues')).flush([]);
    tick();

    const cmp = component as any;
    let page: number | null = null;
    cmp.findFocusedRowPage('asset-1', 25).then((value: number | null) => (page = value));

    const req = httpMock.expectOne((r) => r.url.includes('/approvals/assets/asset-1/page-position'));
    expect(req.request.params.get('view')).toBe('issues');
    expect(req.request.params.has('status')).toBeFalse();
    expect(req.request.params.get('size')).toBe('25');
    req.flush({ page: 1, indexOnPage: 0, totalItems: 4 });

    flushMicrotasks();
    expect(page).not.toBeNull();
    if (page !== null) {
      expect(page).toBe(1);
    }
  }));

  it('uses auditor approval page-position endpoint for cross-page focus routing', fakeAsync(() => {
    createWithRole('AUDITOR');
    httpMock.expectOne((r) => r.url.includes('/approvals/pending')).flush([]);
    tick();

    const cmp = component as any;
    let page: number | null = null;
    cmp.findFocusedRowPage('approval-1', 25).then((value: number | null) => (page = value));

    const req = httpMock.expectOne((r) => r.url.includes('/approvals/approval-1/page-position'));
    expect(req.request.params.get('status')).toBe('PENDING');
    req.flush({ page: 2, indexOnPage: 0, totalItems: 8 });

    flushMicrotasks();
    expect(page).not.toBeNull();
    if (page !== null) {
      expect(page).toBe(2);
    }
  }));

  it('returns null when approval page-position resolve fails', fakeAsync(() => {
    createWithRole('AUDITOR');
    httpMock.expectOne((r) => r.url.includes('/approvals/pending')).flush([]);
    tick();

    const cmp = component as any;
    let page: number | null = 1;
    cmp.findFocusedRowPage('approval-missing', 25).then((value: number | null) => (page = value));

    const req = httpMock.expectOne((r) => r.url.includes('/approvals/approval-missing/page-position'));
    req.flush({ message: 'missing' }, { status: 404, statusText: 'Not Found' });

    flushMicrotasks();
    expect(page).toBeNull();
  }));

  it('activates glow after successful VM focus page resolution', fakeAsync(() => {
    createWithRole('VAULT_MANAGER');
    httpMock.expectOne((r) => r.url.includes('/approvals/issues')).flush([
      {
        assetId: 'asset-1',
        assetName: 'Gold Bar',
        reason: 'Broken seal',
        reportedEntryId: 'entry-1',
        reportedAction: 'ISSUE_REPORTED',
        reportedById: 'custodian-1',
        reportedByName: 'Custodian',
        assetStatus: 'ISSUE_REPORTED',
        reportedAt: new Date().toISOString(),
      },
    ]);
    tick();
    fixture.detectChanges();

    const cmp = component as any;
    cmp.paginator = { pageSize: 25, pageIndex: 0 };
    component.focusStore.setIntent({ id: 'asset-1', tick: 'focus-1', target: 'APPROVAL' });

    void cmp.resolveFocusIfNeeded();
    const req = httpMock.expectOne((r) => r.url.includes('/approvals/assets/asset-1/page-position'));
    req.flush({ page: 0, indexOnPage: 0, totalItems: 1 });

    tick();
    tick(0);
    flushMicrotasks();

    expect(component.activeGlowId()).toBe('asset-1');
  }));

  it('builds issue reason tooltip with audit metadata', fakeAsync(() => {
    createWithRole('VAULT_MANAGER');
    httpMock.expectOne((r) => r.url.includes('/approvals/issues')).flush([]);
    tick();

    const tooltip = component.issueReasonTooltip({
      assetId: 'asset-1',
      assetName: 'Gold Bar',
      reason: 'Broken seal',
      reportedEntryId: '9f1cd2ab-1234-5678-9abc-def123456789',
      reportedAction: 'ISSUE_REPORTED',
      reportedById: 'custodian-1',
      reportedByName: 'Custodian',
      assetStatus: 'ISSUE_REPORTED',
      reportedAt: new Date().toISOString(),
    });

    expect(tooltip).toContain('Broken seal');
    expect(tooltip).toContain('Source: ISSUE_REPORTED');
    expect(tooltip).toContain('Entry: 9f1cd2ab');
  }));
});
