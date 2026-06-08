import { Directive, ElementRef, OnDestroy, effect, inject, input } from '@angular/core';
import { NotificationFocusStore } from './notification-focus.store';

@Directive({
  selector: '[appFocusAnchor]',
  standalone: true,
})
export class FocusAnchorDirective implements OnDestroy {
  readonly appFocusAnchor = input.required<string>();
  readonly elementRef = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly focusStore = inject(NotificationFocusStore, { optional: true });
  private registeredId: string | null = null;

  constructor() {
    effect(() => {
      const id = this.appFocusAnchor();
      if (!this.focusStore) return;
      if (this.registeredId === id) return;

      if (this.registeredId) {
        this.focusStore.unregisterAnchor(this.elementRef.nativeElement);
      }

      this.focusStore.registerAnchor(id, this.elementRef.nativeElement);
      this.registeredId = id;
    });
  }

  ngOnDestroy(): void {
    if (!this.focusStore || !this.registeredId) return;
    this.focusStore.unregisterAnchor(this.elementRef.nativeElement);
    this.registeredId = null;
  }
}
