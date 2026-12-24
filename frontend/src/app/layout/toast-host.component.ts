import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { ToastService } from '../core/toast.service';
import { IconComponent } from '../shared/icon.component';

/** Notifications, rendered once at the app root so every page (incl. sign-in and landing) shows them. */
@Component({
  selector: 'app-toast-host',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="toasts" aria-live="polite">
      @for (t of toast.toasts(); track t.id) {
        <div [class]="'toast ' + t.kind" (click)="toast.dismiss(t.id)">
          <app-icon [name]="t.kind === 'success' ? 'circle-check' : t.kind === 'error' ? 'circle-alert' : 'info'" />
          <span>{{ t.text }}</span>
        </div>
      }
    </div>
  `,
  styles: [`/* ---------- toasts ---------- */
.toasts { position: fixed; right: 20px; bottom: 20px; z-index: 100; display: flex; flex-direction: column; gap: 10px; }
.toast {
  display: flex; align-items: center; gap: 10px; min-width: 260px; max-width: 420px; padding: 12px 16px;
  border-radius: 12px; background: var(--surface); color: var(--text); border: 1px solid var(--border);
  box-shadow: var(--shadow-lg); cursor: pointer; animation: fade-up .25s var(--ease); font-size: .9rem;
}
.toast.success { border-left: 4px solid var(--success); } .toast.success app-icon { color: var(--success); }
.toast.error { border-left: 4px solid var(--danger); } .toast.error app-icon { color: var(--danger); }
.toast.info { border-left: 4px solid var(--accent); } .toast.info app-icon { color: var(--accent); }

`],
})
export class ToastHostComponent {
  protected toast = inject(ToastService);
}
