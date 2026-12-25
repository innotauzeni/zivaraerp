import { ChangeDetectionStrategy, Component, effect, inject, signal } from '@angular/core';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter } from 'rxjs';
import { AuthService } from '../core/auth.service';
import { CartStore } from '../core/cart.store';
import { WishlistStore } from '../core/wishlist.store';
import { NotificationBellComponent } from './notification-bell.component';
import { ThemeService } from '../core/theme.service';
import { IconComponent } from '../shared/icon.component';
import { AvatarComponent } from '../shared/account-ui';
import { LogoComponent } from '../shared/logo.component';
import { MenuStore } from './menu.store';
import { environment } from '../../environments/environment';
import { BrandingService } from '../core/branding.service';

@Component({
  selector: 'app-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, IconComponent, AvatarComponent, NotificationBellComponent, LogoComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './shell.component.html',
  styleUrl: './shell.component.scss',
})
export class ShellComponent {
  protected auth = inject(AuthService);
  protected menu = inject(MenuStore);
  protected theme = inject(ThemeService);
  protected cart = inject(CartStore);
  private wishlist = inject(WishlistStore);
  private router = inject(Router);

  protected readonly brand = inject(BrandingService).name;
  protected readonly sidebarOpen = signal(false);
  protected readonly userMenuOpen = signal(false);
  protected readonly expanded = signal<Set<number>>(new Set());

  constructor() {
    // (re)load menu + cart whenever the signed-in user changes
    effect(() => {
      if (this.auth.isLoggedIn()) {
        this.menu.load().subscribe();
        if (this.auth.can('learning.view')) { this.cart.load().subscribe(); this.wishlist.load(); }
      } else {
        this.menu.clear();
        this.cart.reset();
        this.wishlist.reset();
      }
    });
    this.router.events.pipe(filter(e => e instanceof NavigationEnd)).subscribe(() => {
      this.sidebarOpen.set(false);
      this.userMenuOpen.set(false);
    });
  }

  protected toggle(moduleId: number) {
    this.expanded.update(s => {
      const next = new Set(s);
      next.has(moduleId) ? next.delete(moduleId) : next.add(moduleId);
      return next;
    });
  }

  protected themeIcon() {
    return { light: 'sun', dark: 'moon', system: 'monitor' }[this.theme.mode()];
  }
}
