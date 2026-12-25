import { HttpClient } from '@angular/common/http';
import { Injectable, computed, effect, inject, signal } from '@angular/core';
import { Observable, catchError, of, tap } from 'rxjs';
import { API } from './api.service';
import { ThemeService } from './theme.service';

export interface Branding {
  siteName: string; tagline: string | null; logoUrl: string | null; primaryColor: string; accentColor: string;
  supportEmail: string | null; supportPhone: string | null; address: string | null; footerText: string | null; publicUrl: string;
}

const DEFAULT: Branding = {
  siteName: 'Zivara', tagline: 'Learn. Grow. Know.', logoUrl: null, primaryColor: '#5b4cf0', accentColor: '#0ea5e9',
  supportEmail: null, supportPhone: null, address: null, footerText: null, publicUrl: '',
};

/**
 * White-label branding loaded from the API at startup: name, logo, colours and contacts.
 * Colours are applied as CSS variables (light and dark variants), so the whole app re-themes without a rebuild.
 */
@Injectable({ providedIn: 'root' })
export class BrandingService {
  private http = inject(HttpClient);
  private theme = inject(ThemeService);

  readonly branding = signal<Branding>(DEFAULT);
  readonly name = computed(() => this.branding().siteName);
  readonly tagline = computed(() => this.branding().tagline);
  readonly logoUrl = computed(() => this.branding().logoUrl);
  readonly primary = computed(() => this.branding().primaryColor);
  readonly accent = computed(() => this.branding().accentColor);

  constructor() {
    effect(() => this.apply(this.branding(), this.theme.isDark()));
  }

  load(): Observable<unknown> {
    return this.http.get<Branding>(`${API}/site/branding`).pipe(
      tap(b => this.branding.set({ ...DEFAULT, ...b })),
      catchError(() => of(null)),   // never block the app on branding
    );
  }

  /** Used by the admin page for an instant preview after saving. */
  set(b: Branding) { this.branding.set({ ...DEFAULT, ...b }); }

  private apply(b: Branding, dark: boolean) {
    const root = document.documentElement.style;
    const p = b.primaryColor, a = b.accentColor;
    const primary = dark ? mix(p, '#ffffff', 0.28) : p;
    root.setProperty('--primary', primary);
    root.setProperty('--primary-hover', dark ? mix(p, '#ffffff', 0.38) : mix(p, '#000000', 0.12));
    root.setProperty('--primary-soft', dark ? mix(p, '#0c0e17', 0.78) : mix(p, '#ffffff', 0.88));
    root.setProperty('--primary-text', dark ? '#0c0e17' : contrastText(p));
    root.setProperty('--accent', dark ? mix(a, '#ffffff', 0.2) : a);
    const mid = mix(p, a, 0.5);
    root.setProperty('--hero', dark
      ? `linear-gradient(135deg, ${mix(p, '#000000', 0.15)} 0%, ${mix(mid, '#000000', 0.15)} 55%, ${mix(a, '#000000', 0.2)} 100%)`
      : `linear-gradient(135deg, ${p} 0%, ${mid} 50%, ${a} 100%)`);
    document.title = b.tagline ? `${b.siteName} — ${b.tagline}` : b.siteName;
    document.querySelector('meta[name="theme-color"]')?.setAttribute('content', p);
    if (b.logoUrl) {
      let link = document.querySelector<HTMLLinkElement>('link[rel="icon"]');
      if (!link) { link = document.createElement('link'); link.rel = 'icon'; document.head.appendChild(link); }
      link.type = '';
      link.href = b.logoUrl;
    }
  }
}

/** Mixes two #rrggbb colours; t = share of the second colour. */
export function mix(c1: string, c2: string, t: number): string {
  const a = parse(c1), b = parse(c2);
  const out = a.map((v, i) => Math.round(v + (b[i] - v) * t));
  return '#' + out.map(v => v.toString(16).padStart(2, '0')).join('');
}

function parse(c: string): number[] {
  const h = /^#?([0-9a-f]{6})$/i.exec(c)?.[1] ?? '5b4cf0';
  return [0, 2, 4].map(i => parseInt(h.slice(i, i + 2), 16));
}

/** White or near-black text, whichever reads better on the colour. */
export function contrastText(c: string): string {
  const [r, g, b] = parse(c).map(v => { const s = v / 255; return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4; });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b > 0.45 ? '#0c0e17' : '#ffffff';
}
