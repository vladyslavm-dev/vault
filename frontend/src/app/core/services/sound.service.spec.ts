import { TestBed } from '@angular/core/testing';

import { SoundService } from './sound.service';

describe('SoundService', () => {
  let service: SoundService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [SoundService],
    });

    service = TestBed.inject(SoundService);
  });

  it('toggles the mute state', () => {
    expect(service.isMuted()).toBeFalse();

    service.toggleMute();
    expect(service.isMuted()).toBeTrue();

    service.toggleMute();
    expect(service.isMuted()).toBeFalse();
  });

  it('reuses the same audio context instance', () => {
    const audioContextSpy = jasmine.createSpy('AudioContext');
    class FakeAudioContext {
      currentTime = 0;
      destination = {};

      constructor() {
        audioContextSpy();
      }

      createOscillator(): any {
        return {};
      }

      createGain(): any {
        return {};
      }
    }
    const originalAudioContext = window.AudioContext;
    (window as Window & { AudioContext: typeof AudioContext }).AudioContext = FakeAudioContext as unknown as typeof AudioContext;

    try {
      const first = (service as any).getContext();
      const second = (service as any).getContext();

      expect(first).toBe(second);
      expect(audioContextSpy).toHaveBeenCalledTimes(1);
    } finally {
      (window as Window & { AudioContext: typeof AudioContext }).AudioContext = originalAudioContext;
    }
  });

  it('does not play sounds while muted', () => {
    spyOn<any>(service, 'getContext');

    service.toggleMute();
    service.playApprovalSound();
    service.playTransferSound();
    service.playNotificationSound();
    service.playIntegrityAlert();

    expect((service as any).getContext).not.toHaveBeenCalled();
  });

  it('routes approval, transfer, notification, and integrity sounds to the expected notes', () => {
    const ctx = { currentTime: 10 } as AudioContext;
    spyOn<any>(service, 'getContext').and.returnValue(ctx);
    const playNoteSpy = spyOn<any>(service, 'playNote');

    service.playApprovalSound();
    expect(playNoteSpy.calls.allArgs()).toEqual([
      [ctx, 523.25, 'triangle', 10, 0.15],
      [ctx, 659.25, 'triangle', 10.15, 0.15],
      [ctx, 783.99, 'triangle', 10.3, 0.15],
    ]);

    playNoteSpy.calls.reset();
    service.playTransferSound();
    expect(playNoteSpy).toHaveBeenCalledOnceWith(ctx, 783.99, 'sine', 10, 0.25);

    playNoteSpy.calls.reset();
    service.playNotificationSound();
    expect(playNoteSpy).toHaveBeenCalledOnceWith(ctx, 1318.51, 'sine', 10, 0.12);

    playNoteSpy.calls.reset();
    service.playIntegrityAlert();
    expect(playNoteSpy).toHaveBeenCalledOnceWith(ctx, 220, 'sine', 10, 0.4);
  });

  it('configures oscillator and gain envelopes for each note', () => {
    const setValueAtTime = jasmine.createSpy('setValueAtTime');
    const exponentialRampToValueAtTime = jasmine.createSpy('exponentialRampToValueAtTime');
    const oscillator = {
      type: 'sine' as OscillatorType,
      frequency: { setValueAtTime },
      connect: jasmine.createSpy('connect'),
      start: jasmine.createSpy('start'),
      stop: jasmine.createSpy('stop'),
    };
    const gain = {
      gain: {
        setValueAtTime: jasmine.createSpy('gain.setValueAtTime'),
        exponentialRampToValueAtTime,
      },
      connect: jasmine.createSpy('gain.connect'),
    };
    const ctx = {
      createOscillator: jasmine.createSpy('createOscillator').and.returnValue(oscillator),
      createGain: jasmine.createSpy('createGain').and.returnValue(gain),
      destination: {},
    } as unknown as AudioContext;

    (service as any).playNote(ctx, 440, 'triangle', 5, 0.3);

    expect(oscillator.type).toBe('triangle');
    expect(setValueAtTime).toHaveBeenCalledWith(440, 5);
    expect(gain.gain.setValueAtTime).toHaveBeenCalledWith(0.3, 5);
    expect(exponentialRampToValueAtTime).toHaveBeenCalledWith(0.001, 5.3);
    expect(oscillator.connect).toHaveBeenCalledWith(gain as any);
    expect(gain.connect).toHaveBeenCalledWith((ctx as any).destination);
    expect(oscillator.start).toHaveBeenCalledWith(5);
    expect(oscillator.stop).toHaveBeenCalledWith(5.3);
  });
});
