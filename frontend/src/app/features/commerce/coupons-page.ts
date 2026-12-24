import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../core/auth.service';
import { Coupon, CouponRequest, Course } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { CatalogApi } from '../../data/catalog.api';
import { CommerceApi } from '../../data/commerce.api';
import { UI } from '../../shared/ui';

/**
 * Used by both /instructor/coupons and /admin/coupons. The API scopes everything:
 * instructors see and target only their own courses; admins see all and may create site-wide codes.
 */
@Component({
  selector: 'app-coupons-page',
  imports: [FormsModule, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header [eyebrow]="admin ? 'Administration' : 'Teaching'" title="Coupons"
                       [subtitle]="admin ? 'All discount codes, including site-wide ones.' : 'Discount codes for your courses.'">
        <button class="btn btn-primary" (click)="open(null)"><app-icon name="plus" /> New coupon</button>
      </app-page-header>

      <div class="card pad-0">
        @if (loaded() && !coupons().length) {
          <app-empty icon="ticket-percent" title="No coupons yet" text="Create a code to run a promotion or reward your community.">
            <button class="btn btn-primary" (click)="open(null)">Create coupon</button>
          </app-empty>
        } @else {
          <div class="table-wrap">
            <table class="table">
              <thead><tr><th>Code</th><th>Discount</th><th>Applies to</th><th>Used</th><th>Valid</th><th>Status</th><th></th></tr></thead>
              <tbody>
                @for (c of coupons(); track c.id) {
                  <tr>
                    <td><span class="code">{{ c.code }}</span></td>
                    <td class="strong">{{ c.discountType === 'PERCENT' ? c.discountValue + '%' : (c.discountValue | money) }} off</td>
                    <td class="small">{{ scopeLabel(c) }}</td>
                    <td class="small">{{ c.redemptions }}{{ c.maxRedemptions ? ' / ' + c.maxRedemptions : '' }}</td>
                    <td class="small faint">{{ range(c) }}</td>
                    <td><span class="badge" [class]="'badge ' + (c.status | tone)">{{ c.status === 'USABLE' ? 'Active' : c.status }}</span></td>
                    <td class="right nowrap">
                      <button class="btn btn-ghost btn-icon btn-sm" (click)="copy(c.code)" aria-label="Copy code"><app-icon name="copy" [size]="16" /></button>
                      <button class="btn btn-ghost btn-icon btn-sm" (click)="open(c)" aria-label="Edit"><app-icon name="pencil" [size]="16" /></button>
                      <button class="btn btn-ghost btn-icon btn-sm" (click)="remove(c)" aria-label="Delete"><app-icon name="trash-2" [size]="16" /></button>
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        }
      </div>
    </div>

    <app-modal [title]="editing() ? 'Edit coupon' : 'New coupon'" [open]="modal()" (closed)="modal.set(false)">
      @if (modal()) {
        <form class="form-grid" (ngSubmit)="save()" #f="ngForm">
          <div class="field full">
            <label for="code">Code</label>
            <input id="code" class="input code-input" name="code" [(ngModel)]="form.code" required pattern="[A-Za-z0-9_-]{3,40}" placeholder="LAUNCH25" />
          </div>
          <div class="field">
            <label for="type">Type</label>
            <select id="type" class="select" name="type" [(ngModel)]="form.discountType">
              <option value="PERCENT">Percent off</option>
              <option value="FIXED">Fixed amount off</option>
            </select>
          </div>
          <div class="field">
            <label for="val">{{ form.discountType === 'PERCENT' ? 'Percent (1–100)' : 'Amount (USD)' }}</label>
            <input id="val" class="input" type="number" min="0.01" [max]="form.discountType === 'PERCENT' ? 100 : 100000" step="0.01"
                   name="value" [(ngModel)]="form.discountValue" required />
          </div>
          <div class="field full">
            <label for="course">Applies to</label>
            <select id="course" class="select" name="course" [(ngModel)]="form.courseId">
              <option [ngValue]="null">{{ admin ? 'All courses (site-wide)' : 'All my courses' }}</option>
              @for (c of courses(); track c.id) { <option [ngValue]="c.id">{{ c.title }}</option> }
            </select>
          </div>
          <div class="field">
            <label for="max">Max uses</label>
            <input id="max" class="input" type="number" min="1" name="max" [(ngModel)]="form.maxRedemptions" placeholder="Unlimited" />
          </div>
          <label class="check" style="align-self:end;padding-bottom:10px"><input type="checkbox" name="active" [(ngModel)]="form.active" /> Active</label>
          <div class="field">
            <label for="from">Starts</label>
            <input id="from" class="input" type="datetime-local" name="from" [(ngModel)]="form.startsAt" />
          </div>
          <div class="field">
            <label for="to">Expires</label>
            <input id="to" class="input" type="datetime-local" name="to" [(ngModel)]="form.expiresAt" />
          </div>
          <div class="full row"><span class="spacer"></span>
            <button class="btn btn-ghost" type="button" (click)="modal.set(false)">Cancel</button>
            <button class="btn btn-primary" type="submit" [disabled]="f.invalid">Save coupon</button>
          </div>
        </form>
      }
    </app-modal>
  `,
  styles: [`
    .code { font-family: ui-monospace, Consolas, monospace; font-weight: 700; padding: 4px 8px; border-radius: 6px;
      background: var(--primary-soft); color: var(--primary); letter-spacing: .04em; }
    .code-input { text-transform: uppercase; font-family: ui-monospace, Consolas, monospace; }
    .nowrap { white-space: nowrap; }
  `],
})
export class CouponsPage {
  private commerce = inject(CommerceApi);
  private catalog = inject(CatalogApi);
  private toast = inject(ToastService);
  protected readonly admin = inject(AuthService).can('coupons.manage_all');

  protected readonly coupons = signal<Coupon[]>([]);
  protected readonly courses = signal<Course[]>([]);
  protected readonly loaded = signal(false);
  protected readonly modal = signal(false);
  protected readonly editing = signal<Coupon | null>(null);
  protected form: CouponRequest = this.blank();

  constructor() {
    this.load();
    (this.admin ? this.catalog.adminCourses({ size: 200 }) : this.catalog.mine(0, 200))
      .subscribe(p => this.courses.set(p.content));
  }

  protected scopeLabel(c: Coupon) {
    if (c.courseTitle) return c.courseTitle;
    return c.scope === 'SITEWIDE' ? 'All courses' : `All of ${c.instructorName ?? 'instructor'}'s courses`;
  }

  protected range(c: Coupon) {
    const d = (v: string | null) => (v ? new Date(v).toLocaleDateString() : null);
    if (!c.startsAt && !c.expiresAt) return 'Always';
    return `${d(c.startsAt) ?? 'now'} → ${d(c.expiresAt) ?? 'no end'}`;
  }

  protected open(c: Coupon | null) {
    this.editing.set(c);
    this.form = c
      ? { code: c.code, discountType: c.discountType, discountValue: c.discountValue, courseId: c.courseId,
          maxRedemptions: c.maxRedemptions, startsAt: c.startsAt?.slice(0, 16) ?? null, expiresAt: c.expiresAt?.slice(0, 16) ?? null, active: c.active }
      : this.blank();
    this.modal.set(true);
  }

  protected save() {
    const body: CouponRequest = {
      ...this.form,
      code: this.form.code.trim().toUpperCase(),
      discountValue: Number(this.form.discountValue),
      maxRedemptions: this.form.maxRedemptions ? Number(this.form.maxRedemptions) : null,
      startsAt: this.form.startsAt || null,
      expiresAt: this.form.expiresAt || null,
    };
    this.commerce.saveCoupon(body, this.editing()?.id).subscribe(() => {
      this.modal.set(false);
      this.toast.success('Coupon saved');
      this.load();
    });
  }

  protected remove(c: Coupon) {
    if (!confirm(`Delete coupon ${c.code}?`)) return;
    this.commerce.deleteCoupon(c.id).subscribe(() => { this.toast.success('Coupon deleted'); this.load(); });
  }

  protected copy(code: string) {
    navigator.clipboard?.writeText(code).then(() => this.toast.success(`Copied ${code}`));
  }

  private load() {
    this.commerce.coupons().subscribe(c => { this.coupons.set(c); this.loaded.set(true); });
  }

  private blank(): CouponRequest {
    return { code: '', discountType: 'PERCENT', discountValue: 10, courseId: null, maxRedemptions: null, startsAt: null, expiresAt: null, active: true };
  }
}
