import { Component, inject } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { NavigationRecoveryService } from './core/services/navigation-recovery.service';
import { SessionGuardService } from './core/services/session-guard.service';
import { ThemeStore } from './core/store/theme.store';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [RouterOutlet],
  template: `<router-outlet />`,
})
export class AppComponent {
  // Inject to trigger onInit hook which applies the saved theme class to <body>
  private readonly navigationRecovery = inject(NavigationRecoveryService);
  private readonly themeStore = inject(ThemeStore);
  private readonly sessionGuard = inject(SessionGuardService);
}
