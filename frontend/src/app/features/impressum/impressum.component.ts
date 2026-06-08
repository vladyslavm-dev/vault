import { Component, OnInit } from '@angular/core';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { environment } from '../../../environments/environment';

@Component({
  selector: 'app-impressum',
  standalone: true,
  imports: [MatProgressSpinnerModule],
  template: `
    <div class="redirect-shell">
      <div class="redirect-panel">
        <mat-spinner diameter="40" />
        <p>Redirecting to Impressum...</p>
        <a [href]="impressumUrl">Click here if not redirected automatically</a>
        <a href="/" class="home-link">Back to Home</a>
      </div>
    </div>
  `,
  styles: [`
    :host {
      display: block;
      min-height: 100vh;
      background: var(--vault-preauth-gradient, linear-gradient(145deg, #1a1a2e 0%, #16213e 50%, #0f3460 100%));
    }

    .redirect-shell {
      display: flex;
      align-items: center;
      justify-content: center;
      min-height: 100vh;
      padding: 16px;
    }

    .redirect-panel {
      width: 100%;
      max-width: 560px;
      padding: 32px 28px;
      background: var(--vault-preauth-card-bg, rgba(34, 50, 88, 0.26)) !important;
      border: 1px solid var(--vault-preauth-card-border, rgba(255, 255, 255, 0.22)) !important;
      border-radius: 24px !important;
      backdrop-filter: blur(11px) saturate(110%) !important;
      -webkit-backdrop-filter: blur(11px) saturate(110%) !important;
      box-shadow: var(--vault-preauth-card-shadow, 0 16px 34px rgba(5, 12, 24, 0.26), inset 0 1px 0 rgba(255, 255, 255, 0.1)) !important;
      text-align: center;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      gap: 16px;
    }

    p {
      color: var(--vault-preauth-body, rgba(255, 255, 255, 0.72));
      font-size: 16px;
    }

    a {
      color: var(--vault-preauth-link, #d4af37);
      font-size: 14px;
    }

    a:hover {
      color: var(--vault-preauth-link-hover, #ffd54f);
    }

    .home-link {
      color: var(--vault-preauth-footer-link, rgba(255, 255, 255, 0.7));
    }

    .home-link:hover {
      color: var(--vault-preauth-footer-hover, #d4af37);
    }
  `],
})
export class ImpressumComponent implements OnInit {
  readonly impressumUrl = environment.impressumUrl;

  ngOnInit(): void {
    window.location.href = this.impressumUrl;
  }
}
