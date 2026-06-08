import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';

import { DemoTimerComponent } from './demo-timer.component';

describe('DemoTimerComponent', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [DemoTimerComponent],
      providers: [provideHttpClient()],
    });
  });

  it('formats countdown text with floor-style minute math', () => {
    const fixture = TestBed.createComponent(DemoTimerComponent);
    const component = fixture.componentInstance;

    component.remaining.set(24 * 60 * 60 * 1000);
    expect(component.shortRemainingText()).toBe('24h 00m');

    component.remaining.set((24 * 60 * 60 * 1000) - 1_000);
    expect(component.shortRemainingText()).toBe('23h 59m');

    component.remaining.set((59 * 60 * 1000) + 59_000);
    expect(component.shortRemainingText()).toBe('59m');

    component.remaining.set(0);
    expect(component.shortRemainingText()).toBe('Expired');
    expect(component.fullRemainingText()).toBe('Demo workspace has expired');
  });
});
