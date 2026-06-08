import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Component } from '@angular/core';
import { By } from '@angular/platform-browser';
import { StatusBadgeComponent } from './status-badge.component';

@Component({
  standalone: true,
  imports: [StatusBadgeComponent],
  template: `<app-status-badge [status]="status" [size]="size" />`,
})
class TestHostComponent {
  status = 'ACTIVE';
  size: 'default' | 'large' = 'default';
}

describe('StatusBadgeComponent', () => {
  let host: TestHostComponent;
  let fixture: ComponentFixture<TestHostComponent>;

  function applyTheme(theme: 'theme-dark' | 'theme-light'): void {
    document.body.classList.remove('theme-dark', 'theme-light');
    document.body.classList.add(theme);
    fixture.detectChanges();
  }

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [TestHostComponent],
    }).compileComponents();

    fixture = TestBed.createComponent(TestHostComponent);
    host = fixture.componentInstance;
    fixture.detectChanges();
  });

  afterEach(() => {
    document.body.classList.remove('theme-dark', 'theme-light');
  });

  it('renders the status text', () => {
    const badge = fixture.debugElement.query(By.css('.status-badge'));
    expect(badge.nativeElement.textContent.trim()).toBe('Active');
  });

  it('applies active token color for ACTIVE status', () => {
    const component = fixture.debugElement.query(
      By.directive(StatusBadgeComponent),
    ).componentInstance;
    expect(component.getColor()).toBe('var(--status-active-fg)');
  });

  it('applies in-use token color for IN_USE status', () => {
    host.status = 'IN_USE';
    fixture.detectChanges();

    const component = fixture.debugElement.query(
      By.directive(StatusBadgeComponent),
    ).componentInstance;
    expect(component.getColor()).toBe('var(--status-in-use-fg)');
  });

  it('applies pending-disposal token color for PENDING_DISPOSAL status', () => {
    host.status = 'PENDING_DISPOSAL';
    fixture.detectChanges();

    const component = fixture.debugElement.query(
      By.directive(StatusBadgeComponent),
    ).componentInstance;
    expect(component.getColor()).toBe('var(--status-pending-disposal-fg)');
  });

  it('renders Reported label for ISSUE_REPORTED status', () => {
    host.status = 'ISSUE_REPORTED';
    fixture.detectChanges();

    const badge = fixture.debugElement.query(By.css('.status-badge'));
    expect(badge.nativeElement.textContent.trim()).toBe('Reported');
  });

  it('returns neutral token for unknown status', () => {
    host.status = 'UNKNOWN_STATUS';
    fixture.detectChanges();

    const component = fixture.debugElement.query(
      By.directive(StatusBadgeComponent),
    ).componentInstance;
    expect(component.getColor()).toBe('var(--status-neutral-fg)');
  });

  it('updates displayed text when status changes', () => {
    host.status = 'DISPOSED';
    fixture.detectChanges();

    const badge = fixture.debugElement.query(By.css('.status-badge'));
    expect(badge.nativeElement.textContent.trim()).toBe('Disposed');
  });

  it('applies the large badge class when requested', () => {
    host.size = 'large';
    fixture.detectChanges();

    const badge = fixture.debugElement.query(By.css('.status-badge'));
    expect(badge.nativeElement.classList.contains('badge-large')).toBeTrue();
  });

  it('renders the updated pending-disposal tone in light mode', () => {
    host.status = 'PENDING_DISPOSAL';
    applyTheme('theme-light');

    const badge = fixture.debugElement.query(By.css('.status-badge')).nativeElement as HTMLElement;
    const styles = getComputedStyle(badge);

    expect(styles.color).toBe('rgb(108, 59, 95)');
    expect(styles.borderTopColor).toBe('rgba(108, 59, 95, 0.24)');
  });

  it('renders the updated disposed tone in dark mode', () => {
    host.status = 'DISPOSED';
    applyTheme('theme-dark');

    const badge = fixture.debugElement.query(By.css('.status-badge')).nativeElement as HTMLElement;
    const styles = getComputedStyle(badge);

    expect(styles.color).toBe('rgb(201, 169, 138)');
    expect(styles.borderTopColor).toBe('rgba(201, 169, 138, 0.3)');
  });
});
