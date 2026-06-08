import { Component } from '@angular/core';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatDividerModule } from '@angular/material/divider';
import { RouterLink } from '@angular/router';
import { environment } from '../../../environments/environment';

@Component({
  selector: 'app-data-protection',
  standalone: true,
  imports: [RouterLink, MatCardModule, MatButtonModule, MatIconModule, MatDividerModule],
  template: `
    <div class="data-protection-container">
      <mat-card class="content-card">
        <mat-card-header>
          <mat-card-title>Data Protection</mat-card-title>
        </mat-card-header>

        <mat-card-content>
          <section>
            <h3>Demo Disclaimer</h3>
            <p>
              This application is a technical demonstration. No real assets are
              managed. No real approvals are processed. All interactions occur
              within an isolated sandbox environment designed exclusively for
              evaluation purposes.
            </p>
          </section>

          <mat-divider />

          <section>
            <h3>Automated Deletion</h3>
            <p>
              All demo data, including user accounts, assets, audit trails, and
              approval records, is automatically and permanently deleted after
              24 hours. This process runs on a fixed schedule. No backups of
              demo data are retained.
            </p>
          </section>

          <mat-divider />

          <section>
            <h3>Data Isolation</h3>
            <p>
              User sessions are isolated via unique Workspace IDs. Data created
              in one demo workspace is not visible in another. Workspace
              boundaries are enforced on every request.
            </p>
          </section>

          <mat-divider />

          <section>
            <h3>Cookie Policy</h3>
            <p>Only strictly necessary cookies are used:</p>
            <ul>
              <li>
                <strong>vault_token</strong> — HttpOnly, Secure, SameSite=Strict.
                Used for authentication. Expires when the browser session ends.
              </li>
              <li>
                <strong>vault_refresh</strong> — HttpOnly, Secure, SameSite=Strict.
                Used for token renewal. Expires after 24 hours.
              </li>
              <li>
                <strong>vault_theme</strong> — Not HttpOnly. Stores the
                user's theme preference (light/dark). No expiration.
              </li>
            </ul>
            <p>No third-party cookies or tracking scripts are used.</p>
          </section>

          <mat-divider />

          <section>
            <h3>Security and Rate Limiting</h3>
            <p>
              Authentication endpoints temporarily process client IP addresses
              to enforce rate limits. This is used only for abuse protection.
              The data is evaluated in volatile memory, is not stored in the
              application database, and is not linked to demo workspace data.
            </p>
          </section>

          <mat-divider />

          <section>
            <h3>Contact</h3>
            <p>
              For contact details, please refer to the main website.
            </p>
            <a mat-raised-button [href]="contactUrl" target="_blank" rel="noopener">
              <mat-icon>open_in_new</mat-icon>
              Contact
            </a>
          </section>
        </mat-card-content>

        <mat-card-actions>
          <a mat-button routerLink="/">Back to Home</a>
        </mat-card-actions>
      </mat-card>
    </div>
  `,
  styles: [`
    :host {
      display: block;
      min-height: 100vh;
      background: var(--vault-preauth-gradient, linear-gradient(145deg, #1a1a2e 0%, #16213e 50%, #0f3460 100%));
    }

    .data-protection-container {
      display: flex;
      justify-content: center;
      padding: 48px 24px;
    }

    .content-card {
      max-width: 720px;
      width: 100%;
      background: var(--vault-preauth-card-bg, rgba(34, 50, 88, 0.26)) !important;
      border: 1px solid var(--vault-preauth-card-border, rgba(255, 255, 255, 0.22)) !important;
      border-radius: 24px !important;
      backdrop-filter: blur(11px) saturate(110%) !important;
      -webkit-backdrop-filter: blur(11px) saturate(110%) !important;
      box-shadow: var(--vault-preauth-card-shadow, 0 16px 34px rgba(5, 12, 24, 0.26), inset 0 1px 0 rgba(255, 255, 255, 0.1)) !important;
    }

    mat-card-title {
      color: var(--vault-preauth-brand, #d4af37);
      font-size: 24px;
    }

    section {
      padding: 16px 0;
    }

    h3 {
      color: var(--vault-preauth-body, rgba(255, 255, 255, 0.82));
      margin-bottom: 8px;
    }

    p, li {
      color: var(--vault-preauth-body, rgba(255, 255, 255, 0.72));
      line-height: 1.7;
    }

    ul {
      padding-left: 20px;
    }

    mat-divider {
      border-color: var(--vault-preauth-divider, rgba(212, 175, 55, 0.12));
    }

    mat-card-actions a {
      color: var(--vault-preauth-footer-link, rgba(255, 255, 255, 0.6));
    }

    mat-card-actions a:hover {
      color: var(--vault-preauth-footer-hover, #d4af37);
    }
  `],
})
export class DataProtectionComponent {
  readonly contactUrl = environment.contactUrl;
}
