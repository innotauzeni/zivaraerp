import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { BrandingService } from '../../core/branding.service';
import { ToastService } from '../../core/toast.service';
import { AssignmentsApi, ChildDetail, ChildSummary } from '../../data/assignments.api';
import { ReportCardComponent } from '../../shared/report-card.component';
import { UI } from '../../shared/ui';

/** Family › My children: link a child with their code, then follow their progress, marks, missing work and certificates. */
@Component({
  selector: 'app-children-page',
  imports: [FormsModule, DatePipe, ReportCardComponent, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      @if (detail(); as d) {
        <div class="no-print">
          <app-page-header eyebrow="My children" [title]="d.summary.child.name" subtitle="Courses, progress and marks. Updated as they learn.">
            <button class="btn btn-ghost" type="button" (click)="back()"><app-icon name="chevron-left" [size]="16" /> All children</button>
            <button class="btn btn-outline" type="button" (click)="print()"><app-icon name="printer" [size]="16" /> Print report card</button>
          </app-page-header>
        </div>
        <div class="print-only"><h1>{{ brand() }} — Report card</h1><p>{{ d.summary.child.name }} · {{ today | date: 'longDate' }}</p></div>
        <div class="grid-4 stats no-print">
          <app-stat-card label="Courses" [value]="d.summary.courses" icon="book-open" [hint]="d.summary.completedCourses + ' completed'" />
          <app-stat-card label="Overall mark" [value]="d.summary.average === null ? '–' : d.summary.average + '%'" icon="graduation-cap" />
          <app-stat-card label="Average progress" [value]="d.summary.averageProgress + '%'" icon="trending-up" />
          <app-stat-card label="Missing work" [value]="d.summary.missing" icon="circle-alert" [tone]="d.summary.missing ? 'var(--danger)' : 'var(--primary)'" />
        </div>
        @if (d.summary.dueSoon.length) {
          <div class="card due no-print">
            <strong><app-icon name="clock" [size]="16" /> Due in the next 7 days</strong>
            @for (u of d.summary.dueSoon; track u.assignmentId) {
              <div class="due-row"><span>{{ u.title }} <span class="faint small">· {{ u.courseTitle }}</span></span><span class="small">{{ u.dueAt | date: 'EEE d MMM, HH:mm' }}</span></div>
            }
          </div>
        }
        <app-report-card [courses]="d.courses" />
      } @else {
        <app-page-header eyebrow="Family" title="My children" subtitle="Follow your children's courses, progress and marks." />

        <div class="card link">
          <div class="link-text">
            <strong>Add a child</strong>
            <span class="small muted">Ask your child to open <em>My profile → Parents</em> and create a link code, then type it here.</span>
          </div>
          <input class="input code" [(ngModel)]="code" placeholder="ABCD-2345" maxlength="12" (keydown.enter)="link()" aria-label="Link code" />
          <button class="btn btn-primary" type="button" (click)="link()" [disabled]="busy() || code.replace('-', '').trim().length < 8">{{ busy() ? 'Linking…' : 'Link' }}</button>
        </div>

        @if (children(); as list) {
          @if (!list.length) {
            <app-empty icon="users" title="No children linked yet" text="Once linked, you'll see their courses, progress, marks, missing work and certificates here." />
          } @else {
            <div class="kids">
              @for (c of list; track c.child.id) {
                <article class="card kid">
                  <div class="top">
                    @if (c.child.avatarUrl) { <img class="av" [src]="c.child.avatarUrl" alt="" /> } @else { <div class="av">{{ c.child.name.charAt(0) }}</div> }
                    <div class="who"><h3>{{ c.child.name }}</h3><span class="faint small">{{ c.child.email }}</span></div>
                  </div>
                  <div class="nums">
                    <div><strong>{{ c.average === null ? '–' : c.average + '%' }}</strong><span>overall</span></div>
                    <div><strong>{{ c.averageProgress }}%</strong><span>progress</span></div>
                    <div><strong>{{ c.courses }}</strong><span>courses</span></div>
                    <div><strong>{{ c.certificates }}</strong><span>certificates</span></div>
                  </div>
                  @if (c.missing) { <span class="badge danger">{{ c.missing }} piece{{ c.missing === 1 ? '' : 's' }} of work missing</span> }
                  @if (c.dueSoon.length) { <span class="badge warning">{{ c.dueSoon.length }} due this week</span> }
                  <div class="actions">
                    <button class="btn btn-primary btn-sm" type="button" (click)="open(c.child.id)">View report</button>
                    <button class="btn btn-ghost btn-sm" type="button" (click)="unlink(c)">Unlink</button>
                  </div>
                </article>
              }
            </div>
          }
        } @else { <div class="skeleton" style="height:220px"></div> }
      }
    </div>
  `,
  styles: [`
    .stats { margin: 18px 0 14px; }
    .link { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; margin: 18px 0; }
    .link-text { flex: 1; min-width: 240px; display: flex; flex-direction: column; gap: 2px; }
    .code { width: 160px; text-transform: uppercase; letter-spacing: .12em; font-weight: 700; text-align: center; }
    .kids { display: grid; grid-template-columns: repeat(auto-fill, minmax(300px, 1fr)); gap: 16px; }
    .kid { display: flex; flex-direction: column; gap: 12px; align-items: flex-start; }
    .top { display: flex; gap: 12px; align-items: center; width: 100%; }
    .av { width: 46px; height: 46px; border-radius: 50%; object-fit: cover; display: grid; place-items: center; background: var(--primary-soft); color: var(--primary); font-weight: 800; font-size: 1.2rem; }
    .who { min-width: 0; } .who h3 { margin: 0; font-size: 1.02rem; }
    .nums { display: grid; grid-template-columns: repeat(4, 1fr); gap: 6px; width: 100%; }
    .nums div { display: flex; flex-direction: column; align-items: center; padding: 6px; border-radius: var(--radius-sm); background: var(--surface-2); }
    .nums strong { font-size: 1.05rem; } .nums span { font-size: .68rem; color: var(--text-muted); }
    .actions { display: flex; gap: 6px; margin-top: auto; }
    .due { display: flex; flex-direction: column; gap: 8px; margin-bottom: 14px; }
    .due strong { display: flex; gap: 6px; align-items: center; }
    .due-row { display: flex; justify-content: space-between; gap: 10px; padding-top: 6px; border-top: 1px solid var(--border); }
    .print-only { display: none; }
    @media print { .no-print { display: none !important; } .print-only { display: block; } .print-only h1 { font-size: 1.4rem; margin: 0; } }
  `],
})
export class ChildrenPage {
  private api = inject(AssignmentsApi);
  private toast = inject(ToastService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  protected readonly brand = inject(BrandingService).name;
  protected readonly children = signal<ChildSummary[] | null>(null);
  protected readonly detail = signal<ChildDetail | null>(null);
  protected readonly busy = signal(false);
  protected readonly today = new Date();
  protected code = '';

  constructor() {
    this.route.queryParamMap.subscribe(q => {
      const id = Number(q.get('child')) || null;
      if (id) this.api.child(id).subscribe({ next: d => this.detail.set(d), error: () => this.back() });
      else { this.detail.set(null); this.load(); }
    });
  }

  private load() { this.api.children().subscribe(l => this.children.set(l)); }

  protected open(id: number) { void this.router.navigate([], { queryParams: { child: id } }); }
  protected back() { void this.router.navigate([], { queryParams: {} }); }
  protected print() { window.print(); }

  protected link() {
    this.busy.set(true);
    this.api.linkChild(this.code).subscribe({
      next: c => { this.busy.set(false); this.code = ''; this.toast.success(`${c.child.name} is now linked`); this.load(); },
      error: () => this.busy.set(false),
    });
  }

  protected unlink(c: ChildSummary) {
    if (!confirm(`Stop following ${c.child.name}? They can give you a new code later.`)) return;
    this.api.unlinkChild(c.child.id).subscribe(() => { this.toast.success('Unlinked'); this.load(); });
  }
}
