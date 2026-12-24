import { Injectable, computed, effect, signal } from '@angular/core';
import { storage } from './storage';

export type ThemeMode = 'light' | 'dark' | 'system';

@Injectable({ providedIn: 'root' })
export class ThemeService {
  readonly mode = signal<ThemeMode>((storage.get('theme') as ThemeMode) || 'system');
  private readonly systemDark = signal(matchMedia('(prefers-color-scheme: dark)').matches);
  readonly isDark = computed(() => this.mode() === 'dark' || (this.mode() === 'system' && this.systemDark()));

  constructor() {
    matchMedia('(prefers-color-scheme: dark)').addEventListener('change', e => this.systemDark.set(e.matches));
    effect(() => {
      const mode = this.mode();
      const root = document.documentElement;
      if (mode === 'system') delete root.dataset['theme']; else root.dataset['theme'] = mode;
      storage.set('theme', mode === 'system' ? null : mode);
    });
  }

  /** light -> dark -> system -> light */
  cycle() {
    const next: Record<ThemeMode, ThemeMode> = { light: 'dark', dark: 'system', system: 'light' };
    this.mode.set(next[this.mode()]);
  }
}
