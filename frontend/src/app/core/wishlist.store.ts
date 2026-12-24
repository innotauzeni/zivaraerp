import { Injectable, computed, inject, signal } from '@angular/core';
import { EngagementApi } from '../data/engagement.api';
import { ToastService } from './toast.service';

/** Ids of the signed-in user's saved courses, so every heart button stays in sync. */
@Injectable({ providedIn: 'root' })
export class WishlistStore {
  private api = inject(EngagementApi);
  private toast = inject(ToastService);
  private readonly ids = signal<ReadonlySet<number>>(new Set());
  readonly count = computed(() => this.ids().size);

  has(courseId: number) { return this.ids().has(courseId); }

  load() { this.api.wishlistIds().subscribe({ next: ids => this.ids.set(new Set(ids)), error: () => {} }); }

  reset() { this.ids.set(new Set()); }

  toggle(courseId: number, title?: string) {
    const saved = this.has(courseId);
    const next = new Set(this.ids());
    saved ? next.delete(courseId) : next.add(courseId);
    this.ids.set(next); // optimistic
    const req = saved ? this.api.removeFromWishlist(courseId) : this.api.addToWishlist(courseId);
    req.subscribe({
      next: ids => {
        this.ids.set(new Set(ids));
        this.toast.success(saved ? 'Removed from wishlist' : `Saved${title ? ' “' + title + '”' : ''} to your wishlist`);
      },
      error: () => this.load(),
    });
  }
}
