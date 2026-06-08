import { Injectable, signal } from '@angular/core';

@Injectable({ providedIn: 'root' })
export class SoundService {
  private audioCtx: AudioContext | null = null;
  private readonly muted = signal(false);

  readonly isMuted = this.muted.asReadonly();

  toggleMute(): void {
    this.muted.update((m) => !m);
  }

  /** Ascending C5 -> E5 -> G5 triangle wave, approval confirmation */
  playApprovalSound(): void {
    if (this.muted()) return;
    const ctx = this.getContext();
    const notes = [523.25, 659.25, 783.99]; // C5, E5, G5
    notes.forEach((freq, i) => {
      this.playNote(ctx, freq, 'triangle', ctx.currentTime + i * 0.15, 0.15);
    });
  }

  /** Single G5 sine wave, transfer notification */
  playTransferSound(): void {
    if (this.muted()) return;
    const ctx = this.getContext();
    this.playNote(ctx, 783.99, 'sine', ctx.currentTime, 0.25);
  }

  /** Short E6 sine ping, subtle notification arrival */
  playNotificationSound(): void {
    if (this.muted()) return;
    const ctx = this.getContext();
    this.playNote(ctx, 1318.51, 'sine', ctx.currentTime, 0.12);
  }

  /** Low subtle sine tone for integrity alert (non-jarring) */
  playIntegrityAlert(): void {
    if (this.muted()) return;
    const ctx = this.getContext();
    this.playNote(ctx, 220.0, 'sine', ctx.currentTime, 0.4);
  }

  private getContext(): AudioContext {
    if (!this.audioCtx) {
      this.audioCtx = new AudioContext();
    }
    return this.audioCtx;
  }

  private playNote(
    ctx: AudioContext,
    frequency: number,
    type: OscillatorType,
    startTime: number,
    duration: number,
  ): void {
    const oscillator = ctx.createOscillator();
    const gain = ctx.createGain();

    oscillator.type = type;
    oscillator.frequency.setValueAtTime(frequency, startTime);

    // Quick fade-out to avoid clicks
    gain.gain.setValueAtTime(0.3, startTime);
    gain.gain.exponentialRampToValueAtTime(0.001, startTime + duration);

    oscillator.connect(gain);
    gain.connect(ctx.destination);

    oscillator.start(startTime);
    oscillator.stop(startTime + duration);
  }
}
