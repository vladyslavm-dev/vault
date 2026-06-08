import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideHttpClient } from '@angular/common/http';

import { ApiService } from './api.service';

describe('ApiService', () => {
  let service: ApiService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });

    service = TestBed.inject(ApiService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('builds GET requests with stringified query params and credentials', () => {
    service.get('/assets', { status: 'ACTIVE', page: 2, archived: false }).subscribe();

    const req = httpMock.expectOne((request) => request.url === '/backend/assets');
    expect(req.request.method).toBe('GET');
    expect(req.request.withCredentials).toBeTrue();
    expect(req.request.params.get('status')).toBe('ACTIVE');
    expect(req.request.params.get('page')).toBe('2');
    expect(req.request.params.get('archived')).toBe('false');
    req.flush([]);
  });

  it('builds GET requests without params when none are supplied', () => {
    service.get('/audit').subscribe();

    const req = httpMock.expectOne((request) => request.url === '/backend/audit');
    expect(req.request.params.keys().length).toBe(0);
    expect(req.request.withCredentials).toBeTrue();
    req.flush([]);
  });

  it('builds POST and PUT requests with credentials', () => {
    service.post('/auth/login', { displayName: 'Admin' }).subscribe();
    service.put('/assets/1', { name: 'Gold Bar' }).subscribe();

    const postReq = httpMock.expectOne('/backend/auth/login');
    expect(postReq.request.method).toBe('POST');
    expect(postReq.request.withCredentials).toBeTrue();
    postReq.flush({});

    const putReq = httpMock.expectOne('/backend/assets/1');
    expect(putReq.request.method).toBe('PUT');
    expect(putReq.request.withCredentials).toBeTrue();
    putReq.flush({});
  });

  it('builds DELETE requests with credentials', () => {
    service.delete('/notifications').subscribe();

    const req = httpMock.expectOne('/backend/notifications');
    expect(req.request.method).toBe('DELETE');
    expect(req.request.withCredentials).toBeTrue();
    req.flush({});
  });
});
