import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { convertToParamMap, provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { ActivatedRoute } from '@angular/router';
import { Clipboard } from '@angular/cdk/clipboard';
import { MatDialog } from '@angular/material/dialog';

import { AssetDetailComponent } from './asset-detail.component';
import { AuthStore } from '../../core/store/auth.store';
import { SoundService } from '../../core/services/sound.service';
import { ToastService } from '../../core/services/toast.service';

describe('AssetDetailComponent', () => {
  let fixture: ComponentFixture<AssetDetailComponent>;
  let component: AssetDetailComponent;
  let httpMock: HttpTestingController;
  let authStore: any;
  let clipboard: jasmine.SpyObj<Clipboard>;
  let toast: jasmine.SpyObj<ToastService>;

  beforeEach(async () => {
    clipboard = jasmine.createSpyObj<Clipboard>('Clipboard', ['copy']);
    toast = jasmine.createSpyObj<ToastService>('ToastService', ['success']);

    await TestBed.configureTestingModule({
      imports: [AssetDetailComponent, NoopAnimationsModule],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Clipboard, useValue: clipboard },
        { provide: MatDialog, useValue: jasmine.createSpyObj<MatDialog>('MatDialog', ['open']) },
        { provide: SoundService, useValue: jasmine.createSpyObj<SoundService>('SoundService', ['playTransferSound']) },
        { provide: ToastService, useValue: toast },
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: {
              paramMap: convertToParamMap({ id: 'asset-1' }),
            },
          },
        },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(AssetDetailComponent);
    component = fixture.componentInstance;
    httpMock = TestBed.inject(HttpTestingController);
    authStore = TestBed.inject(AuthStore);
  });

  afterEach(() => {
    authStore.clearUser();
    httpMock.verify();
  });

  function setUser(role: 'ADMIN' | 'VAULT_MANAGER' | 'CUSTODIAN' | 'AUDITOR'): void {
    authStore.setUser({
      id: `${role.toLowerCase()}-1`,
      email: `${role.toLowerCase()}@test.local`,
      role,
      workspaceId: 'ws-1',
      displayName: role,
      workspaceExpiresAt: new Date(Date.now() + 60 * 60 * 1000).toISOString(),
    });
  }

  function flushAsset(overrides: Partial<any> = {}): void {
    fixture.detectChanges();
    httpMock.expectOne((request) => request.url.includes('/assets/asset-1')).flush({
      id: 'asset-1',
      name: 'Gold Bar',
      description: 'Reserve asset under custody',
      category: 'FINANCIAL',
      referenceId: 'AST-1234ABCD',
      estimatedValue: 1000,
      homeLocation: 'Finance Unit',
      displayLocation: 'Red Tag Storage',
      status: 'PENDING_DISPOSAL',
      custodianId: 'custodian-1',
      custodianName: 'Custodian 1_demo',
      custodianActive: true,
      workspaceId: 'ws-1',
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString(),
      recentAuditEntries: [
        {
          id: 'entry-1',
          assetId: 'asset-1',
          action: 'DISPOSAL_REQUESTED',
          details: 'Gold Bar — Retention expired',
          userId: 'user-1',
          userName: 'Manager_demo',
          previousHash: 'GENESIS',
          hash: 'abcdef1234567890abcdef1234567890abcdef1234567890abcdef1234567890',
          valid: true,
          workspaceId: 'ws-1',
          createdAt: new Date().toISOString(),
        },
      ],
      ...overrides,
    });
    tick();
    fixture.detectChanges();
  }

  it('renders the stable six-card summary with assigned and home locations', fakeAsync(() => {
    flushAsset();

    const text = fixture.nativeElement.textContent;
    expect(text).toContain('Reference ID');
    expect(text).toContain('AST-1234ABCD');
    expect(text).toContain('Assigned Location');
    expect(text).toContain('Red Tag Storage');
    expect(text).toContain('Finance Unit');
    expect(text).toContain('Home Location');
    expect(fixture.nativeElement.querySelector('.summary-value-pill')?.textContent).toContain('1.000,00');
    expect(text).not.toContain('Estimated Value');
    expect(text).not.toContain('Updated');
  }));

  it('uses the full-width shell layout and keeps details out of the generic truncation class', fakeAsync(() => {
    flushAsset();

    expect(fixture.nativeElement.querySelector('.asset-detail-shell')).toBeTruthy();
    expect(fixture.nativeElement.querySelector('.audit-card')).toBeTruthy();
    expect(fixture.nativeElement.querySelector('.metric-grid')).toBeTruthy();
    expect(fixture.nativeElement.querySelectorAll('.metric-card').length).toBe(6);
    expect(fixture.nativeElement.querySelector('.summary-value-pill')).toBeTruthy();
    expect(fixture.nativeElement.querySelector('.headline-meta .summary-value-pill')).toBeFalsy();
    expect(fixture.nativeElement.querySelector('.details-cell')).toBeTruthy();
    expect(fixture.nativeElement.querySelector('.details-cell.truncate-cell')).toBeFalsy();
  }));

  it('keeps the same six cards and hides only the financial value pill when not applicable', fakeAsync(() => {
    flushAsset({
      estimatedValue: null,
      homeLocation: 'Server Room',
      displayLocation: 'Server Room',
      status: 'ACTIVE',
    });

    const text = fixture.nativeElement.textContent;
    expect(text).not.toContain('Estimated Value');
    expect(text).toContain('Assigned Location');
    expect(text).toContain('Home Location');
    expect(fixture.nativeElement.querySelectorAll('.metric-card').length).toBe(6);
    expect(fixture.nativeElement.querySelector('.summary-value-pill')).toBeFalsy();
  }));

  it('copies the full metric value and shows the standard toast', fakeAsync(() => {
    const longCustodianName = 'Custodian 1_demo_with_a_very_long_suffix_for_copy_checks';
    flushAsset({ custodianName: longCustodianName });

    const cards = Array.from(fixture.nativeElement.querySelectorAll('.metric-card')) as HTMLButtonElement[];
    const custodianCard = cards.find((card) => card.textContent?.includes('Current Custodian'));

    expect(custodianCard).toBeTruthy();
    custodianCard!.click();

    expect(clipboard.copy).toHaveBeenCalledWith(longCustodianName);
    expect(toast.success).toHaveBeenCalledWith('Copied to clipboard');
  }));

  it('shows the transfer action for custodians on active assets', fakeAsync(() => {
    setUser('CUSTODIAN');
    flushAsset({
      status: 'ACTIVE',
      displayLocation: 'Finance Unit',
    });

    const text = fixture.nativeElement.textContent;
    expect(text).toContain('Transfer');
    expect(text).not.toContain('Request Disposal');
  }));

  it('shows disposal action for vault managers on issue-reported assets and renders audit details', fakeAsync(() => {
    setUser('VAULT_MANAGER');
    flushAsset({
      status: 'ISSUE_REPORTED',
      displayLocation: 'Material Review Hold',
      recentAuditEntries: [
        {
          id: 'entry-1',
          assetId: 'asset-1',
          action: 'DISPOSAL_REQUESTED',
          details: 'Gold Bar — Retention expired',
          userId: 'user-1',
          userName: 'Manager_demo',
          previousHash: 'GENESIS',
          hash: 'abcdef1234567890abcdef1234567890abcdef1234567890abcdef1234567890',
          valid: true,
          workspaceId: 'ws-1',
          createdAt: new Date().toISOString(),
        },
      ],
    });

    const text = fixture.nativeElement.textContent;
    expect(text).toContain('Request Disposal');
    expect(text).toContain('Gold Bar — Retention expired');
    expect(fixture.nativeElement.querySelector('.audit-header')).toBeTruthy();
    expect(fixture.nativeElement.querySelector('.audit-content')).toBeTruthy();
    expect(fixture.nativeElement.querySelector('.hash-code')?.textContent).toContain('...');
  }));

  it('renders Unassigned and allows direct disposal for unassigned active assets', fakeAsync(() => {
    setUser('VAULT_MANAGER');
    flushAsset({
      status: 'ACTIVE',
      custodianId: null,
      custodianName: null,
      custodianActive: null,
      displayLocation: 'Finance Unit',
    });

    const text = fixture.nativeElement.textContent;
    expect(text).toContain('Unassigned');
    expect(text).toContain('Request Disposal');
  }));
});
