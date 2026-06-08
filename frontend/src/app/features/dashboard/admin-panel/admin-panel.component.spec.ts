import { ComponentFixture, TestBed, fakeAsync, flushMicrotasks, tick } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter, Router } from '@angular/router';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { By } from '@angular/platform-browser';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';

import { AdminPanelComponent } from './admin-panel.component';
import { ApiService } from '../../../core/services/api.service';
import { ToastService } from '../../../core/services/toast.service';
import { AuthStore } from '../../../core/store/auth.store';

class MockToastService {
  success = jasmine.createSpy('success');
  info = jasmine.createSpy('info');
  warning = jasmine.createSpy('warning');
  error = jasmine.createSpy('error');
}

const mockAuthStore = {
  user: () => ({
    id: 'admin-1',
    email: 'admin@test.local',
    role: 'ADMIN',
    workspaceId: 'ws-1',
    displayName: 'Admin',
    workspaceExpiresAt: null,
  }),
};

describe('AdminPanelComponent', () => {
  let fixture: ComponentFixture<AdminPanelComponent>;
  let component: AdminPanelComponent;
  let httpMock: HttpTestingController;
  let dialog: MatDialog;
  const routeStub = {
    snapshot: {
      queryParamMap: convertToParamMap({ sortBy: '', sortDir: '', role: 'ALL' }),
      queryParams: {},
    },
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AdminPanelComponent, NoopAnimationsModule],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: ActivatedRoute, useValue: routeStub },
        { provide: ToastService, useClass: MockToastService },
        { provide: AuthStore, useValue: mockAuthStore },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(AdminPanelComponent);
    component = fixture.componentInstance;
    httpMock = TestBed.inject(HttpTestingController);
    dialog = TestBed.inject(MatDialog);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('hides all action buttons for admin-locked users', fakeAsync(() => {
    fixture.detectChanges();

    httpMock.expectOne((req) => req.url.endsWith('/admin/users')).flush([
      {
        id: 'former-1',
        displayName: 'Former Employee',
        role: 'CUSTODIAN',
        active: false,
        adminLocked: true,
        createdAt: new Date().toISOString(),
        lastLoginAt: null,
      },
    ]);
    tick();
    fixture.detectChanges();

    const actionButtons = fixture.debugElement.queryAll(By.css('td.mat-mdc-cell button[mat-icon-button]'));
    expect(actionButtons.length).toBe(0);
  }));

  it('keeps reset + disable/enable actions for normal users', fakeAsync(() => {
    fixture.detectChanges();

    httpMock.expectOne((req) => req.url.endsWith('/admin/users')).flush([
      {
        id: 'custodian-2',
        displayName: 'Custodian 2',
        role: 'CUSTODIAN',
        active: true,
        adminLocked: false,
        createdAt: new Date().toISOString(),
        lastLoginAt: null,
      },
    ]);
    tick();
    fixture.detectChanges();

    const actionButtons = fixture.debugElement.queryAll(By.css('td.mat-mdc-cell button[mat-icon-button]'));
    expect(actionButtons.length).toBe(2);
  }));

  it('applies the role filter and syncs the URL params', fakeAsync(() => {
    const router = TestBed.inject(Router);
    const navigateSpy = spyOn(router, 'navigate').and.resolveTo(true);

    fixture.detectChanges();

    httpMock.expectOne((req) => req.url.endsWith('/admin/users')).flush([
      {
        id: 'admin-1',
        displayName: 'Admin',
        role: 'ADMIN',
        active: true,
        adminLocked: false,
        createdAt: new Date().toISOString(),
        lastLoginAt: null,
      },
      {
        id: 'custodian-2',
        displayName: 'Custodian',
        role: 'CUSTODIAN',
        active: true,
        adminLocked: false,
        createdAt: new Date().toISOString(),
        lastLoginAt: null,
      },
    ]);
    tick();

    component.onRoleFilterChange('CUSTODIAN');

    expect(component.roleFilter()).toBe('CUSTODIAN');
    expect(component.dataSource.filter).toBe('CUSTODIAN');
    expect(component.dataSource.filterPredicate(component.dataSource.data[0], 'CUSTODIAN')).toBeFalse();
    expect(component.dataSource.filterPredicate(component.dataSource.data[1], 'CUSTODIAN')).toBeTrue();
    expect(navigateSpy).toHaveBeenCalledWith([], {
      queryParams: { role: 'CUSTODIAN' },
      replaceUrl: true,
    });
  }));

  it('opens the export dialog with the current user rows', fakeAsync(() => {
    const openSpy = spyOn(dialog, 'open');

    fixture.detectChanges();

    httpMock.expectOne((req) => req.url.endsWith('/admin/users')).flush([
      {
        id: 'custodian-2',
        displayName: 'Custodian 2',
        role: 'CUSTODIAN',
        active: true,
        adminLocked: false,
        createdAt: new Date().toISOString(),
        lastLoginAt: null,
      },
    ]);
    tick();

    component.openExportDialog();

    const config = openSpy.calls.mostRecent().args[1] as { data: { title: string; data: unknown[] } };
    expect(config.data.title).toBe('Export User Management');
    expect(config.data.data.length).toBe(1);
  }));

  it('reloads users after creating a new account', fakeAsync(() => {
    spyOn(dialog, 'open').and.returnValue({
      afterClosed: () => of(true),
    } as any);

    fixture.detectChanges();

    httpMock.expectOne((req) => req.url.endsWith('/admin/users')).flush([]);
    tick();

    void component.openCreateUserDialog();
    flushMicrotasks();

    httpMock.expectOne((req) => req.url.endsWith('/admin/users')).flush([
      {
        id: 'custodian-3',
        displayName: 'Custodian 3',
        role: 'CUSTODIAN',
        active: true,
        adminLocked: false,
        createdAt: new Date().toISOString(),
        lastLoginAt: null,
      },
    ]);
    tick();

    expect(component.dataSource.data.length).toBe(1);
  }));

  it('resets passwords after confirmation and shows the generated password dialog', fakeAsync(() => {
    const openSpy = spyOn(dialog, 'open').and.returnValues(
      { afterClosed: () => of(true) } as any,
      {} as any,
    );

    fixture.detectChanges();
    httpMock.expectOne((req) => req.url.endsWith('/admin/users')).flush([]);
    tick();

    void component.resetPassword({
      id: 'custodian-2',
      displayName: 'Custodian 2',
      role: 'CUSTODIAN',
      active: true,
      adminLocked: false,
      createdAt: new Date().toISOString(),
      lastLoginAt: null,
    });
    flushMicrotasks();

    httpMock.expectOne((req) => req.url.endsWith('/admin/users/custodian-2/reset-password')).flush({
      userId: 'custodian-2',
      generatedPassword: 'Pass-1234',
    });
    flushMicrotasks();

    expect(openSpy.calls.count()).toBe(2);
  }));

  it('toggles user status after confirmation and reloads the list', fakeAsync(() => {
    const toast = TestBed.inject(ToastService) as unknown as MockToastService;
    const api = TestBed.inject(ApiService);

    fixture.detectChanges();
    httpMock.expectOne((req) => req.url.endsWith('/admin/users')).flush([]);
    tick();

    spyOn(dialog, 'open').and.returnValue({ afterClosed: () => of(true) } as any);
    spyOn(api, 'put').and.returnValue(of({}));
    const loadUsersSpy = spyOn<any>(component, 'loadUsers').and.resolveTo();

    void component.toggleUserActive({
      id: 'custodian-2',
      displayName: 'Custodian 2',
      role: 'CUSTODIAN',
      active: true,
      adminLocked: false,
      createdAt: new Date().toISOString(),
      lastLoginAt: null,
    });
    flushMicrotasks();

    expect(toast.success).toHaveBeenCalledWith('User disabled successfully');
    expect(api.put).toHaveBeenCalledWith('/admin/users/custodian-2/disable', {});
    expect(loadUsersSpy).toHaveBeenCalled();
  }));

  it('uses fallback role colors and disables self/admin-locked toggles', () => {
    expect(component.roleColor('UNKNOWN')).toBe('#757575');
    expect(component.canManageCredentials({ adminLocked: true } as any)).toBeFalse();
    expect(component.canToggleUser({ adminLocked: false, id: 'admin-1' } as any)).toBeFalse();
    expect(component.canToggleUser({ adminLocked: false, id: 'other-user' } as any)).toBeTrue();
  });
});
