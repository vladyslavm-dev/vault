import { ComponentFixture, TestBed, fakeAsync, flushMicrotasks, tick } from '@angular/core/testing';
import { convertToParamMap, provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { of } from 'rxjs';

import { VaultOverviewComponent } from './vault-overview.component';
import { AuthStore } from '../../../core/store/auth.store';

describe('VaultOverviewComponent', () => {
  let fixture: ComponentFixture<VaultOverviewComponent>;
  let component: VaultOverviewComponent;
  let httpMock: HttpTestingController;
  let authStore: any;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [VaultOverviewComponent, NoopAnimationsModule],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    authStore = TestBed.inject(AuthStore);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    authStore.clearUser();
    httpMock.verify();
  });

  function createWithAdmin(): void {
    authStore.setUser({
      id: 'admin-1',
      email: 'admin@test.local',
      role: 'ADMIN',
      workspaceId: 'ws-1',
      displayName: 'Admin',
      workspaceExpiresAt: new Date(Date.now() + 60 * 60 * 1000).toISOString(),
    });

    fixture = TestBed.createComponent(VaultOverviewComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  function createWithVaultManager(): void {
    authStore.setUser({
      id: 'manager-1',
      email: 'manager@test.local',
      role: 'VAULT_MANAGER',
      workspaceId: 'ws-1',
      displayName: 'Manager',
      workspaceExpiresAt: new Date(Date.now() + 60 * 60 * 1000).toISOString(),
    });

    fixture = TestBed.createComponent(VaultOverviewComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  function flushVaultManagerInit(custodians: Array<{ id: string; displayName: string }> = []): void {
    httpMock.expectOne((r) => r.url.includes('/transfers/custodians')).flush(custodians);
    httpMock.expectOne((r) => r.url.includes('/assets')).flush({
      content: [],
      totalElements: 0,
      totalPages: 0,
      number: 0,
      size: 25,
    });
    tick();
    fixture.detectChanges();
  }

  function assetRow() {
    return {
      id: 'asset-1',
      name: 'Gold Bar',
      category: 'FINANCIAL',
      referenceId: 'AST-1234ABCD',
      estimatedValue: 1000,
      homeLocation: 'Finance Unit',
      displayLocation: 'Finance Unit',
      status: 'ACTIVE',
      custodianId: 'custodian-1',
      custodianActive: true,
      workspaceId: 'ws-1',
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString(),
    };
  }

  function flushInitialAssets(): void {
    httpMock.expectOne((r) => r.url.includes('/assets')).flush({
      content: [],
      totalElements: 0,
      totalPages: 0,
      number: 0,
      size: 25,
    });
    tick();
  }

  it('does not force reload when only focusTick changes for the same asset', fakeAsync(() => {
    createWithAdmin();
    flushInitialAssets();

    const cmp = component as any;
    cmp.dataSource.data = [assetRow()];
    component.selectedStatus.set('ALL');
    component.selectedCategory.set('ALL');
    component.focusStore.setIntent({ id: 'asset-1', tick: '100', target: 'ASSET' });

    const changed = cmp.applyRouteParams(
      convertToParamMap({ sortBy: 'updatedAt', sortDir: 'desc', focus: 'asset-1', focusTick: '101' }),
    );

    expect(changed).toBeFalse();
    expect(component.focusStore.pendingTick()).toBe('101');
  }));

  it('toggles notification-focus-active class only while glow is active', fakeAsync(() => {
    createWithAdmin();
    flushInitialAssets();

    component.dataSource.data = [assetRow()];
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

  it('queries asset page-position endpoint for focus routing', fakeAsync(() => {
    createWithAdmin();
    flushInitialAssets();

    let page: number | null = null;
    (component as any).findFocusedAssetPage('asset-1', 'updatedAt', 'desc', 25)
      .then((value: number | null) => (page = value));

    const req = httpMock.expectOne((r) => r.url.includes('/assets/asset-1/page-position'));
    expect(req.request.params.get('sortBy')).toBe('updatedAt');
    expect(req.request.params.get('sortDir')).toBe('desc');
    expect(req.request.params.get('size')).toBe('25');
    req.flush({ page: 3, indexOnPage: 0, totalItems: 17 });

    flushMicrotasks();
    expect<number | null>(page).toBe(3);
  }));

  it('returns null when asset page-position resolve fails', fakeAsync(() => {
    createWithAdmin();
    flushInitialAssets();

    let page: number | null = 1;
    (component as any).findFocusedAssetPage('asset-missing', 'updatedAt', 'desc', 25)
      .then((value: number | null) => (page = value));

    const req = httpMock.expectOne((r) => r.url.includes('/assets/asset-missing/page-position'));
    req.flush({ message: 'missing' }, { status: 404, statusText: 'Not Found' });

    flushMicrotasks();
    expect(page).toBeNull();
  }));

  it('report issue presets use the approved issue reasons', fakeAsync(() => {
    createWithAdmin();
    flushInitialAssets();

    const dialogOpenSpy = spyOn((component as any).dialog, 'open').and.returnValue({
      afterClosed: () => of(null),
    } as any);

    void component.onReportIssue(assetRow());
    flushMicrotasks();

    const dialogConfig = dialogOpenSpy.calls.mostRecent().args[1] as { data: { presets: string[] } };
    const data = dialogConfig.data;
    expect(data.presets).toEqual([
      'Broken seal',
      'Physical damage',
      'Device fault',
      'Record mismatch',
    ]);
  }));

  it('renders displayLocation and em dash for missing estimated value', fakeAsync(() => {
    createWithAdmin();
    flushInitialAssets();

    component.dataSource.data = [{
      ...assetRow(),
      category: 'HARDWARE',
      estimatedValue: null,
      displayLocation: 'Red Tag Storage',
      status: 'PENDING_DISPOSAL',
    }];
    fixture.detectChanges();

    const cells = fixture.nativeElement.querySelectorAll('td.mat-mdc-cell');
    expect(cells[2].textContent.trim()).toBe('—');
    expect(cells[4].textContent).toContain('Red Tag Storage');
  }));

  it('request disposal presets use the approved disposal reasons', fakeAsync(() => {
    createWithVaultManager();
    flushVaultManagerInit();

    const dialogOpenSpy = spyOn((component as any).dialog, 'open').and.returnValue({
      afterClosed: () => of(null),
    } as any);

    void component.onRequestDisposal({
      ...assetRow(),
      status: 'ACTIVE',
      custodianId: null,
      custodianActive: null,
      estimatedValue: null,
    });
    flushMicrotasks();

    const dialogConfig = dialogOpenSpy.calls.mostRecent().args[1] as { data: { presets: string[] } };
    expect(dialogConfig.data.presets).toEqual([
      'Failed inspection',
      'Damaged beyond repair',
      'Obsolete unit',
      'Retention expired',
    ]);
  }));

  it('shows assign then direct-disposal actions for unassigned active VM rows', fakeAsync(() => {
    createWithVaultManager();
    flushVaultManagerInit([{ id: 'custodian-1', displayName: 'Custodian 1' }]);

    component.dataSource.data = [{
      ...assetRow(),
      custodianId: null,
      custodianActive: null,
    }];
    fixture.detectChanges();

    const icons = Array.from(fixture.nativeElement.querySelectorAll('td.mat-mdc-cell mat-icon'))
      .map((icon) => (icon as HTMLElement).textContent?.trim())
      .filter(Boolean);

    expect(icons).toContain('person_add_alt_1');
    expect(icons).toContain('delete_forever');
  }));

  it('shows only manage_accounts for active assets held by inactive custodians', fakeAsync(() => {
    createWithVaultManager();
    flushVaultManagerInit([{ id: 'custodian-1', displayName: 'Custodian 1' }]);

    component.dataSource.data = [{
      ...assetRow(),
      custodianId: 'former-1',
      custodianActive: false,
    }];
    fixture.detectChanges();

    const icons = Array.from(fixture.nativeElement.querySelectorAll('td.mat-mdc-cell mat-icon'))
      .map((icon) => (icon as HTMLElement).textContent?.trim())
      .filter(Boolean);

    expect(icons).toContain('manage_accounts');
    expect(icons).not.toContain('person_add_alt_1');
    expect(icons).not.toContain('delete_forever');
  }));

  it('shows no VM override controls for active-custodian rows', fakeAsync(() => {
    createWithVaultManager();
    flushVaultManagerInit([{ id: 'custodian-1', displayName: 'Custodian 1' }]);

    component.dataSource.data = [assetRow()];
    fixture.detectChanges();

    const icons = Array.from(fixture.nativeElement.querySelectorAll('td.mat-mdc-cell mat-icon'))
      .map((icon) => (icon as HTMLElement).textContent?.trim())
      .filter(Boolean);

    expect(icons).not.toContain('person_add_alt_1');
    expect(icons).not.toContain('delete_forever');
    expect(icons).not.toContain('manage_accounts');
  }));
});
