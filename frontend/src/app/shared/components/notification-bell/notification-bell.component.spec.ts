import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { signal } from '@angular/core';
import { provideRouter, Router } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { By } from '@angular/platform-browser';

import { NotificationBellComponent } from './notification-bell.component';
import { SoundService } from '../../../core/services/sound.service';
import { ToastService } from '../../../core/services/toast.service';
import { WebSocketService } from '../../../core/services/websocket.service';

class MockSoundService {
  playNotificationSound = jasmine.createSpy('playNotificationSound');
}

class MockToastService {
  info = jasmine.createSpy('info');
  warning = jasmine.createSpy('warning');
  error = jasmine.createSpy('error');
}

class MockWebSocketService {
  readonly notificationEvent = signal(0);
}

describe('NotificationBellComponent', () => {
  let fixture: ComponentFixture<NotificationBellComponent>;
  let component: NotificationBellComponent;
  let httpMock: HttpTestingController;
  let router: Router;
  let toast: MockToastService;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [NotificationBellComponent, NoopAnimationsModule],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: SoundService, useClass: MockSoundService },
        { provide: ToastService, useClass: MockToastService },
        { provide: WebSocketService, useClass: MockWebSocketService },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(NotificationBellComponent);
    component = fixture.componentInstance;
    httpMock = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    toast = TestBed.inject(ToastService) as unknown as MockToastService;
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('hides Open link when notification is not openable', fakeAsync(() => {
    fixture.detectChanges();

    const listReq = httpMock.expectOne((req) => req.url.endsWith('/notifications'));
    listReq.flush([
      {
        id: 'n-1',
        userId: 'u-1',
        title: 'Hidden target',
        message: 'Unavailable',
        type: 'APPROVAL_REQUESTED',
        read: true,
        referenceId: 'ref-1',
        workspaceId: 'ws-1',
        createdAt: new Date().toISOString(),
        openable: false,
        resolutionState: 'UNAVAILABLE',
        targetType: 'UNAVAILABLE',
      },
    ]);
    tick();
    fixture.detectChanges();

    const openLinks = fixture.debugElement.queryAll(By.css('.notif-open-link'));
    expect(openLinks.length).toBe(0);
  }));

  it('uses resolver endpoint for Open navigation', fakeAsync(() => {
    spyOn(router, 'navigateByUrl').and.returnValue(Promise.resolve(true));

    fixture.detectChanges();
    httpMock.expectOne((req) => req.url.endsWith('/notifications')).flush([
      {
        id: 'n-2',
        userId: 'u-1',
        title: 'Integrity Alert',
        message: 'Verify chain',
        type: 'INTEGRITY_ALERT',
        read: true,
        referenceId: 'entry-1',
        workspaceId: 'ws-1',
        createdAt: new Date().toISOString(),
        openable: true,
        resolutionState: 'DIRECT',
        targetType: 'QUEUE_ROW',
      },
    ]);
    tick();

    const notif = component.notifications()[0];
    void component.openReference(notif, new MouseEvent('click'));
    tick();

    httpMock.expectOne((req) => req.url.endsWith('/notifications/n-2/resolve') && req.method === 'POST').flush({
      action: 'ROUTE',
      targetType: 'QUEUE_ROW',
      route: '/dashboard/audit',
      query: { verify: '1', focusEntry: 'entry-1' },
      message: null,
      markRead: true,
    });
    tick();

    expect(router.navigateByUrl).toHaveBeenCalledWith('/dashboard/audit?verify=1&focusEntry=entry-1');
  }));

  it('does not show user toast when resolver returns TOAST_ONLY in production env tests', fakeAsync(() => {
    fixture.detectChanges();
    httpMock.expectOne((req) => req.url.endsWith('/notifications')).flush([
      {
        id: 'n-3',
        userId: 'u-1',
        title: 'Old transfer',
        message: 'Stale',
        type: 'TRANSFER_REQUESTED',
        read: true,
        referenceId: 'transfer-1',
        workspaceId: 'ws-1',
        createdAt: new Date().toISOString(),
        openable: true,
        resolutionState: 'DIRECT',
        targetType: 'QUEUE_ROW',
      },
    ]);
    tick();

    const notif = component.notifications()[0];
    void component.openReference(notif, new MouseEvent('click'));
    tick();

    httpMock.expectOne((req) => req.url.endsWith('/notifications/n-3/resolve') && req.method === 'POST').flush({
      action: 'TOAST_ONLY',
      targetType: 'UNAVAILABLE',
      route: null,
      query: null,
      message: 'Referenced item is no longer available.',
      markRead: true,
    });
    tick();

    expect(toast.info).not.toHaveBeenCalled();
    expect(toast.warning).not.toHaveBeenCalled();
  }));

  it('appends focusTick when resolver route query contains focus', fakeAsync(() => {
    spyOn(router, 'navigateByUrl').and.returnValue(Promise.resolve(true));

    fixture.detectChanges();
    httpMock.expectOne((req) => req.url.endsWith('/notifications')).flush([
      {
        id: 'n-4',
        userId: 'u-1',
        title: 'Issue Reported',
        message: 'Open issue',
        type: 'ISSUE_REPORTED',
        read: true,
        referenceId: 'asset-1',
        workspaceId: 'ws-1',
        createdAt: new Date().toISOString(),
        openable: true,
        resolutionState: 'DIRECT',
        targetType: 'QUEUE_ROW',
      },
    ]);
    tick();

    const notif = component.notifications()[0];
    void component.openReference(notif, new MouseEvent('click'));
    tick();

    httpMock.expectOne((req) => req.url.endsWith('/notifications/n-4/resolve') && req.method === 'POST').flush({
      action: 'ROUTE',
      targetType: 'QUEUE_ROW',
      route: '/dashboard/approvals',
      query: { view: 'issues', focus: 'asset-1' },
      message: null,
      markRead: true,
    });
    tick();

    const navigatedTo = (router.navigateByUrl as jasmine.Spy).calls.mostRecent().args[0] as string;
    expect(navigatedTo).toContain('/dashboard/approvals?');
    expect(navigatedTo).toContain('view=issues');
    expect(navigatedTo).toContain('focus=asset-1');
    expect(navigatedTo).toMatch(/focusTick=\d+-\d+/);
  }));

  it('does not append focusTick when resolver route query has no focus', fakeAsync(() => {
    spyOn(router, 'navigateByUrl').and.returnValue(Promise.resolve(true));

    fixture.detectChanges();
    httpMock.expectOne((req) => req.url.endsWith('/notifications')).flush([
      {
        id: 'n-5',
        userId: 'u-1',
        title: 'Open audit',
        message: 'Open audit target',
        type: 'INTEGRITY_ALERT',
        read: true,
        referenceId: 'entry-1',
        workspaceId: 'ws-1',
        createdAt: new Date().toISOString(),
        openable: true,
        resolutionState: 'DIRECT',
        targetType: 'QUEUE_ROW',
      },
    ]);
    tick();

    const notif = component.notifications()[0];
    void component.openReference(notif, new MouseEvent('click'));
    tick();

    httpMock.expectOne((req) => req.url.endsWith('/notifications/n-5/resolve') && req.method === 'POST').flush({
      action: 'ROUTE',
      targetType: 'QUEUE_ROW',
      route: '/dashboard/audit',
      query: { verify: '1', focusEntry: 'entry-1' },
      message: null,
      markRead: true,
    });
    tick();

    const navigatedTo = (router.navigateByUrl as jasmine.Spy).calls.mostRecent().args[0] as string;
    expect(navigatedTo).toContain('/dashboard/audit?');
    expect(navigatedTo).toContain('verify=1');
    expect(navigatedTo).toContain('focusEntry=entry-1');
    expect(navigatedTo).not.toContain('focusTick=');
  }));

  it('does not show a dev warning toast when focus-target navigation returns false', fakeAsync(() => {
    spyOn(router, 'navigateByUrl').and.returnValue(Promise.resolve(false));

    fixture.detectChanges();
    httpMock.expectOne((req) => req.url.endsWith('/notifications')).flush([
      {
        id: 'n-6',
        userId: 'u-1',
        title: 'Issue Report Rejected',
        message: 'Open active asset',
        type: 'ISSUE_REPORT_REJECTED',
        read: true,
        referenceId: 'asset-7',
        workspaceId: 'ws-1',
        createdAt: new Date().toISOString(),
        openable: true,
        resolutionState: 'DIRECT',
        targetType: 'QUEUE_ROW',
      },
    ]);
    tick();

    const notif = component.notifications()[0];
    void component.openReference(notif, new MouseEvent('click'));
    tick();

    httpMock.expectOne((req) => req.url.endsWith('/notifications/n-6/resolve') && req.method === 'POST').flush({
      action: 'ROUTE',
      targetType: 'QUEUE_ROW',
      route: '/dashboard',
      query: { status: 'ACTIVE', focus: 'asset-7' },
      message: null,
      markRead: true,
    });
    tick();

    const navigatedTo = (router.navigateByUrl as jasmine.Spy).calls.mostRecent().args[0] as string;
    expect(navigatedTo).toContain('/dashboard?');
    expect(navigatedTo).toContain('status=ACTIVE');
    expect(navigatedTo).toContain('focus=asset-7');
    expect(navigatedTo).toMatch(/focusTick=\d+-\d+/);
    expect(toast.warning).not.toHaveBeenCalled();
  }));

  it('maps ASSET_PENDING_DISPOSAL to icon and color', () => {
    expect(component.getIcon('ASSET_PENDING_DISPOSAL')).toBe('hourglass_top');
    expect(component.getColor('ASSET_PENDING_DISPOSAL')).toBe('#ffa726');
  });

  it('renders concise asset-first notification copy', fakeAsync(() => {
    fixture.detectChanges();

    httpMock.expectOne((req) => req.url.endsWith('/notifications')).flush([
      {
        id: 'n-7',
        userId: 'u-1',
        title: 'Pending Disposal',
        message: 'Escrow Packet — requested by Manager_demo',
        type: 'ASSET_PENDING_DISPOSAL',
        read: false,
        referenceId: 'asset-1',
        workspaceId: 'ws-1',
        createdAt: new Date().toISOString(),
        openable: true,
        resolutionState: 'DIRECT',
        targetType: 'QUEUE_ROW',
      },
    ]);
    tick();
    fixture.detectChanges();

    const trigger = fixture.debugElement.query(By.css('button[mat-icon-button]')).nativeElement as HTMLButtonElement;
    trigger.click();
    httpMock.expectOne((req) => req.url.endsWith('/notifications')).flush([
      {
        id: 'n-7',
        userId: 'u-1',
        title: 'Pending Disposal',
        message: 'Escrow Packet — requested by Manager_demo',
        type: 'ASSET_PENDING_DISPOSAL',
        read: false,
        referenceId: 'asset-1',
        workspaceId: 'ws-1',
        createdAt: new Date().toISOString(),
        openable: true,
        resolutionState: 'DIRECT',
        targetType: 'QUEUE_ROW',
      },
    ]);
    tick();
    fixture.detectChanges();

    const message = document.querySelector('.cdk-overlay-container .notif-message') as HTMLElement | null;
    expect(message?.textContent?.trim()).toBe('Escrow Packet — requested by Manager_demo');
  }));
});
