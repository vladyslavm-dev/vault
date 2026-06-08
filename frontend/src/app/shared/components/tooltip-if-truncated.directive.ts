import { AfterViewInit, Directive, ElementRef, OnDestroy, inject } from '@angular/core';
import { MatTooltip } from '@angular/material/tooltip';

@Directive({
  selector: '[appTooltipIfTruncated]',
  standalone: true,
})
export class TooltipIfTruncatedDirective implements AfterViewInit, OnDestroy {
  private readonly elementRef = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly tooltip = inject(MatTooltip, { optional: true });
  private resizeObserver?: ResizeObserver;

  ngAfterViewInit(): void {
    if (!this.tooltip) return;
    this.scheduleUpdate();
    if (typeof ResizeObserver !== 'undefined') {
      this.resizeObserver = new ResizeObserver(() => this.scheduleUpdate());
      this.resizeObserver.observe(this.elementRef.nativeElement);
    }
  }

  ngOnDestroy(): void {
    this.resizeObserver?.disconnect();
  }

  private updateTooltipState(): void {
    if (!this.tooltip) return;
    const element = this.elementRef.nativeElement;
    const truncated = element.scrollWidth > element.clientWidth || element.scrollHeight > element.clientHeight;
    this.tooltip.disabled = !truncated;
  }

  private scheduleUpdate(): void {
    if (typeof requestAnimationFrame === 'function') {
      requestAnimationFrame(() => this.updateTooltipState());
      return;
    }
    setTimeout(() => this.updateTooltipState());
  }
}
