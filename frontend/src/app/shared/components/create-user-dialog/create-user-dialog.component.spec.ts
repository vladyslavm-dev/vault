import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { Clipboard } from '@angular/cdk/clipboard';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { of, Subject } from 'rxjs';

import { CreateUserDialogComponent } from './create-user-dialog.component';
import { ToastService } from '../../../core/services/toast.service';

describe('CreateUserDialogComponent', () => {
  let fixture: ComponentFixture<CreateUserDialogComponent>;
  let component: CreateUserDialogComponent;
  let dialogRefSpy: { close: jasmine.Spy; backdropClick: () => Subject<MouseEvent>; keydownEvents: () => Subject<KeyboardEvent> };
  let dialogSpy: jasmine.SpyObj<MatDialog>;

  beforeEach(async () => {
    const backdrop$ = new Subject<MouseEvent>();
    const keydown$ = new Subject<KeyboardEvent>();
    dialogRefSpy = {
      close: jasmine.createSpy('close'),
      backdropClick: () => backdrop$,
      keydownEvents: () => keydown$,
    };
    dialogSpy = jasmine.createSpyObj<MatDialog>('MatDialog', ['open']);

    await TestBed.configureTestingModule({
      imports: [CreateUserDialogComponent, NoopAnimationsModule],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MatDialogRef, useValue: dialogRefSpy },
        { provide: MatDialog, useValue: dialogSpy },
        { provide: Clipboard, useValue: jasmine.createSpyObj<Clipboard>('Clipboard', ['copy']) },
        { provide: ToastService, useValue: jasmine.createSpyObj<ToastService>('ToastService', ['success']) },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(CreateUserDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('closes immediately when the form is pristine', () => {
    component.onCancel();

    expect(dialogSpy.open).not.toHaveBeenCalled();
    expect(dialogRefSpy.close).toHaveBeenCalledWith(false);
  });

  it('confirms before discarding a dirty form', fakeAsync(() => {
    spyOn((component as any).dialog, 'open').and.returnValue({
      afterClosed: () => of(true),
    } as any);

    component.form.controls.displayName.setValue('Custodian 1');
    component.form.markAsDirty();
    component.onCancel();
    tick();

    expect((component as any).dialog.open).toHaveBeenCalled();
    expect(dialogRefSpy.close).toHaveBeenCalledWith(false);
  }));

  it('warns before closing when a generated password is visible', fakeAsync(() => {
    spyOn((component as any).dialog, 'open').and.returnValue({
      afterClosed: () => of(true),
    } as any);

    component.generatedPassword.set('Pass-1234');
    component.onCancel();
    tick();

    expect((component as any).dialog.open).toHaveBeenCalled();
    expect(dialogRefSpy.close).toHaveBeenCalledWith(false);
  }));
});
