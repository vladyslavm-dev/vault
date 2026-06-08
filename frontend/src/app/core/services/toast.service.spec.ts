import { TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';

import { ToastService } from './toast.service';

describe('ToastService', () => {
  let service: ToastService;
  let snackBar: jasmine.SpyObj<MatSnackBar>;

  beforeEach(() => {
    snackBar = jasmine.createSpyObj<MatSnackBar>('MatSnackBar', ['open']);

    TestBed.configureTestingModule({
      providers: [
        ToastService,
        { provide: MatSnackBar, useValue: snackBar },
      ],
    });

    service = TestBed.inject(ToastService);
  });

  it('opens success toasts with the expected style and duration', () => {
    service.success('Saved');

    expect(snackBar.open).toHaveBeenCalledWith('Saved', 'Close', {
      duration: 3000,
      panelClass: ['toast-success'],
    });
  });

  it('opens error toasts with the expected style and duration', () => {
    service.error('Failed');

    expect(snackBar.open).toHaveBeenCalledWith('Failed', 'Close', {
      duration: 5000,
      panelClass: ['toast-error'],
    });
  });

  it('opens warning toasts with the expected style and duration', () => {
    service.warning('Careful');

    expect(snackBar.open).toHaveBeenCalledWith('Careful', 'Close', {
      duration: 4000,
      panelClass: ['toast-warning'],
    });
  });

  it('opens info toasts with the expected style and duration', () => {
    service.info('Heads up');

    expect(snackBar.open).toHaveBeenCalledWith('Heads up', 'Close', {
      duration: 3000,
      panelClass: ['toast-info'],
    });
  });

  it('opens persistent toasts without a timeout', () => {
    service.persistent('Waiting');

    expect(snackBar.open).toHaveBeenCalledWith('Waiting', 'Dismiss', {
      panelClass: ['toast-persistent'],
    });
  });
});
