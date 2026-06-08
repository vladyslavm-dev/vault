import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { By } from '@angular/platform-browser';

import { LoginComponent } from './login.component';

describe('LoginComponent', () => {
  let component: LoginComponent;
  let fixture: ComponentFixture<LoginComponent>;
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [LoginComponent, NoopAnimationsModule],
      providers: [
        provideRouter([{ path: 'dashboard', component: LoginComponent }]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(LoginComponent);
    component = fixture.componentInstance;
    httpMock = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('form is invalid when empty', () => {
    expect(component.form.valid).toBeFalse();
  });

  it('form is valid with one character in both fields', () => {
    component.form.patchValue({ displayName: 'a', password: 'b' });
    expect(component.form.valid).toBeTrue();
  });

  it('submit button is disabled when form is invalid', () => {
    fixture.detectChanges();
    const button = fixture.debugElement.query(By.css('button[type="submit"]'));
    expect(button.nativeElement.disabled).toBeTrue();
  });

  it('submit button is enabled when form is valid', () => {
    component.form.patchValue({ displayName: 'a', password: 'b' });
    fixture.detectChanges();
    const button = fixture.debugElement.query(By.css('button[type="submit"]'));
    expect(button.nativeElement.disabled).toBeFalse();
  });

  it('does not render inline field error messages', () => {
    component.form.controls.displayName.markAsTouched();
    component.form.controls.password.markAsTouched();
    fixture.detectChanges();
    const errors = fixture.debugElement.queryAll(By.css('mat-error'));
    expect(errors.length).toBe(0);
  });

  it('togglePasswordVisibility toggles hidePassword signal', () => {
    expect(component.hidePassword()).toBeTrue();
    component.togglePasswordVisibility();
    expect(component.hidePassword()).toBeFalse();
    component.togglePasswordVisibility();
    expect(component.hidePassword()).toBeTrue();
  });

  it('password field type reflects hidePassword state', () => {
    fixture.detectChanges();
    const input = fixture.debugElement.query(By.css('input[formControlName="password"]'));
    expect(input.nativeElement.type).toBe('password');

    component.togglePasswordVisibility();
    fixture.detectChanges();
    expect(input.nativeElement.type).toBe('text');
  });

  it('password field enforces maxlength 128', () => {
    fixture.detectChanges();
    const input = fixture.debugElement.query(By.css('input[formControlName="password"]'));
    expect(input.nativeElement.getAttribute('maxlength')).toBe('128');
  });

  it('does not submit when form is invalid', () => {
    component.onSubmit();
    httpMock.expectNone(() => true);
    expect(component.loading()).toBeFalse();
  });
});
