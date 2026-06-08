import {
  signalStore,
  withState,
  withMethods,
  withHooks,
  patchState,
} from '@ngrx/signals';

export type ThemeMode = 'light' | 'dark';

export interface ThemeState {
  mode: ThemeMode;
}

const STORAGE_KEY = 'vault-theme';

function loadTheme(): ThemeMode {
  try {
    const stored = localStorage.getItem(STORAGE_KEY);
    if (stored === 'light' || stored === 'dark') return stored;
  } catch {
    // localStorage unavailable (SSR, private browsing edge cases)
  }
  return 'dark';
}

// Applies the theme class to <body> so CSS can switch between dark and light
function applyThemeToDOM(mode: ThemeMode): void {
  document.body.classList.remove('theme-dark', 'theme-light');
  document.body.classList.add(`theme-${mode}`);
}

export const ThemeStore = signalStore(
  { providedIn: 'root' },
  withState<ThemeState>({ mode: loadTheme() }),
  withMethods((store) => ({
    toggleTheme(): void {
      const next: ThemeMode = store.mode() === 'dark' ? 'light' : 'dark';
      patchState(store, { mode: next });
      localStorage.setItem(STORAGE_KEY, next);
      applyThemeToDOM(next);
    },
  })),
  withHooks({
    onInit(store) {
      // Apply saved theme on app startup
      applyThemeToDOM(store.mode());
    },
  }),
);
