import { ChangeDetectionStrategy, Component, inject, input, signal, effect } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { CertificateView } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { ContentApi } from '../../data/content.api';
import { UI } from '../../shared/ui';
import { environment } from '../../../environments/environment';
import { BrandingService } from '../../core/branding.service';

/** The learner's certificates with view / download / share. */
@Component({
  selector: 'app-certificates-page',
  imports: [RouterLink, DatePipe, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Learning" title="Certificates" subtitle="Earned by completing every lesson and passing the final exam." />
      @if (loaded() && !list().length) {
        <div class="card"><app-empty icon="award" title="No certificates yet" text="Finish a course (and its exam) to earn your first certificate.">
          <a class="btn btn-primary" routerLink="/my-learning">Continue learning</a></app-empty></div>
      }
      <div class="grid grid-3">
        @for (c of list(); track c.code) {
          <article class="card cert">
            <div class="ribbon"><app-icon name="award" [size]="28" /></div>
            <span class="eyebrow">Certificate of completion</span>
            <h3>{{ c.courseTitle }}</h3>
            <span class="muted small">Taught by {{ c.instructorName }} · {{ c.issuedAt | date: 'mediumDate' }}</span>
            @if (c.examPercent !== null) { <span class="badge success">Final exam {{ c.examPercent }}%</span> }
            <span class="mono faint small">ID {{ c.code }}</span>
            <div class="row wrap" style="margin-top:auto">
              <a class="btn btn-primary btn-sm" [href]="api.pdfUrl(c.code)" target="_blank" rel="noopener"><app-icon name="eye" [size]="14" /> View</a>
              <a class="btn btn-outline btn-sm" [href]="api.pdfUrl(c.code, true)"><app-icon name="download" [size]="14" /> PDF</a>
              <button class="btn btn-ghost btn-sm" (click)="share(c)"><app-icon name="share-2" [size]="14" /> Share link</button>
            </div>
          </article>
        }
      </div>
    </div>
  `,
  styles: [`
    .cert { position: relative; display: flex; flex-direction: column; gap: 8px; overflow: hidden; border-top: 4px solid #c9a227; }
    .ribbon { width: 54px; height: 54px; border-radius: 50%; display: grid; place-items: center; color: #fff; background: #c9a227; box-shadow: 0 8px 20px -8px #c9a227; }
    .eyebrow { font-size: .72rem; font-weight: 700; letter-spacing: .08em; text-transform: uppercase; color: var(--primary); margin-top: 4px; }
  `],
})
export class CertificatesPage {
  protected api = inject(ContentApi);
  private toast = inject(ToastService);
  protected readonly list = signal<CertificateView[]>([]);
  protected readonly loaded = signal(false);

  constructor() {
    this.api.myCertificates().subscribe(c => { this.list.set(c); this.loaded.set(true); });
  }

  protected share(c: CertificateView) {
    const url = `${location.origin}/verify/${c.code}`;
    if (navigator.share) navigator.share({ title: c.courseTitle, url }).catch(() => {});
    else navigator.clipboard?.writeText(url).then(() => this.toast.success('Verification link copied'));
  }
}

/** Public page anyone can open to check a certificate. */
@Component({
  selector: 'app-verify-page',
  imports: [RouterLink, DatePipe, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="wrap">
      <a class="brand" routerLink="/"><span class="mark"><app-icon name="graduation-cap" [size]="20" /></span>{{ brand() }}</a>
      <section class="card box">
        @if (cert(); as c) {
          <div class="seal ok"><app-icon name="badge-check" [size]="40" /></div>
          <h1>Valid certificate</h1>
          <p class="muted">This certificate was issued by {{ brand() }}.</p>
          <div class="details">
            <div class="kv"><span class="muted">Awarded to</span><strong>{{ c.learnerName }}</strong></div>
            <div class="kv"><span class="muted">Course</span><strong>{{ c.courseTitle }}</strong></div>
            <div class="kv"><span class="muted">Instructor</span><span>{{ c.instructorName }}</span></div>
            <div class="kv"><span class="muted">Issued</span><span>{{ c.issuedAt | date: 'longDate' }}</span></div>
            @if (c.examPercent !== null) { <div class="kv"><span class="muted">Final exam</span><span>{{ c.examPercent }}%</span></div> }
            <div class="kv"><span class="muted">Certificate ID</span><span class="mono">{{ c.code }}</span></div>
          </div>
          <div class="row wrap" style="justify-content:center">
            <a class="btn btn-primary" [href]="api.pdfUrl(c.code)" target="_blank" rel="noopener"><app-icon name="eye" /> View certificate</a>
            <a class="btn btn-outline" [routerLink]="['/courses', c.courseId]">See the course</a>
          </div>
        } @else if (missing()) {
          <div class="seal bad"><app-icon name="circle-x" [size]="40" /></div>
          <h1>Certificate not found</h1>
          <p class="muted">No certificate has the ID <span class="mono">{{ code() }}</span>. Check it was typed correctly.</p>
        } @else { <app-spinner [size]="36" /> }
      </section>
    </div>
  `,
  styles: [`
    :host { display: block; min-height: 100vh; background: var(--bg); }
    .wrap { max-width: 560px; margin: 0 auto; padding: 32px 16px; display: flex; flex-direction: column; gap: 24px; align-items: center; }
    .brand { display: flex; align-items: center; gap: 10px; font-weight: 800; font-size: 1.15rem; color: var(--text); }
    .mark { width: 36px; height: 36px; border-radius: 11px; display: grid; place-items: center; color: #fff; background: var(--hero); }
    .box { width: 100%; display: flex; flex-direction: column; align-items: center; gap: 12px; text-align: center; padding: 32px 24px; }
    .seal { width: 80px; height: 80px; border-radius: 50%; display: grid; place-items: center; }
    .seal.ok { background: var(--success-soft); color: var(--success); }
    .seal.bad { background: var(--danger-soft); color: var(--danger); }
    .details { width: 100%; text-align: left; padding: 8px 16px; border-radius: var(--radius); background: var(--surface-2); }
  `],
})
export class VerifyPage {
  protected api = inject(ContentApi);
  readonly code = input.required<string>();
  protected readonly brand = inject(BrandingService).name;
  protected readonly cert = signal<CertificateView | null>(null);
  protected readonly missing = signal(false);

  constructor() {
    effect(() => this.api.verify(this.code()).subscribe({ next: c => this.cert.set(c), error: () => this.missing.set(true) }));
  }
}
