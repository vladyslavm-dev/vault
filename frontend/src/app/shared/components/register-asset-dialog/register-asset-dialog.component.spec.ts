import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import { of, Subject } from 'rxjs';

import { RegisterAssetDialogComponent } from './register-asset-dialog.component';

describe('RegisterAssetDialogComponent', () => {
  let fixture: ComponentFixture<RegisterAssetDialogComponent>;
  let component: RegisterAssetDialogComponent;
  let httpMock: HttpTestingController;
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
      imports: [RegisterAssetDialogComponent, NoopAnimationsModule],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MatDialogRef, useValue: dialogRefSpy },
        { provide: MatDialog, useValue: dialogSpy },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(RegisterAssetDialogComponent);
    component = fixture.componentInstance;
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  function flushCustodians(): void {
    httpMock.expectOne((request) => request.url.includes('/transfers/custodians')).flush([]);
    tick();
    fixture.detectChanges();
  }

  it('uses a location mat-select and no reference-id input', fakeAsync(() => {
    fixture.detectChanges();
    flushCustodians();

    expect(fixture.nativeElement.querySelector('mat-select[formcontrolname="homeLocation"]')).toBeTruthy();
    expect(fixture.nativeElement.querySelector('input[formcontrolname="referenceId"]')).toBeFalsy();
    expect(fixture.nativeElement.querySelector('input[formcontrolname="serialNumber"]')).toBeFalsy();
  }));

  it('shows Estimated Value only for FINANCIAL and clears it when category changes away', fakeAsync(() => {
    fixture.detectChanges();
    flushCustodians();

    expect(fixture.nativeElement.textContent).not.toContain('Estimated Value');

    component.form.controls.category.setValue('FINANCIAL');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Estimated Value');

    component.form.controls.estimatedValue.setValue(1500);
    component.form.controls.category.setValue('HARDWARE');
    fixture.detectChanges();

    expect(component.form.controls.estimatedValue.value).toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain('Estimated Value');
  }));

  it('caps asset name at 20 characters in the form input', fakeAsync(() => {
    fixture.detectChanges();
    flushCustodians();

    const nameInput: HTMLInputElement = fixture.nativeElement.querySelector('input[formcontrolname="name"]');
    expect(nameInput.getAttribute('maxlength')).toBe('20');
  }));

  it('exposes alphabetically sorted categories and locations in the dialog model', fakeAsync(() => {
    fixture.detectChanges();
    flushCustodians();

    expect(component.categories).toEqual([
      'CREDENTIAL',
      'EQUIPMENT',
      'FINANCIAL',
      'HARDWARE',
      'PROTOTYPE',
    ]);
    expect(component.homeLocations).toEqual([
      'Finance Unit',
      'Information Security',
      'Legal Counsel',
      'Marketing Studio',
      'R&D Hardware Lab',
      'Secure Archives',
      'Server Room',
      'Software Engineering',
    ]);
  }));

  it('removes the old forced minimum-width contract from the dialog grid', fakeAsync(() => {
    fixture.detectChanges();
    flushCustodians();

    const form = fixture.nativeElement.querySelector('.form-layout') as HTMLElement;
    const field = fixture.nativeElement.querySelector('mat-form-field') as HTMLElement;
    const formStyles = getComputedStyle(form);
    const fieldStyles = getComputedStyle(field);

    expect(formStyles.minWidth).toBe('0px');
    expect(fieldStyles.minWidth).toBe('0px');
  }));

  it('allows registering an unassigned asset', fakeAsync(() => {
    fixture.detectChanges();
    flushCustodians();

    expect(component.form.controls.custodianId.hasError('required')).toBeFalse();
    expect(component.form.controls.custodianId.value).toBeNull();
  }));

  it('asks for confirmation before closing a dirty form', fakeAsync(() => {
    fixture.detectChanges();
    flushCustodians();
    spyOn((component as any).dialog, 'open').and.returnValue({
      afterClosed: () => of(true),
    } as any);

    component.form.controls.name.setValue('Vault Stock');
    component.form.markAsDirty();
    component.onCancel();
    tick();

    expect((component as any).dialog.open).toHaveBeenCalled();
    expect(dialogRefSpy.close).toHaveBeenCalledWith(false);
  }));
});
