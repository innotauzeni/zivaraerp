import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AdminDashboard } from '../../core/models';
import { AdminApi } from '../../data/admin.api';
import { formatMoney } from '../../shared/format';
import { BarChartComponent, UI } from '../../shared/ui';

@Component({
  selector: 'app-admin-dashboard',
  imports: [RouterLink, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (d(); as d) {
      <div class="stack">
        <div class="grid grid-4">
          <app-stat-card label="Gross revenue" [value]="money(d.grossRevenue)" icon="trending-up" tone="var(--success)"
                         [hint]="'Platform ' + money(d.platformRevenue)" />
          <app-stat-card label="Users" [value]="d.totalUsers" icon="users" [hint]="'+' + d.newUsers30d + ' in the last 30 days'" />
          <app-stat-card label="Enrollments" [value]="d.totalEnrollments" icon="graduation-cap" tone="var(--accent)"
                         [hint]="d.publishedCourses + ' published courses'" />
          <app-stat-card label="Paid orders" [value]="d.paidOrders" icon="receipt" tone="var(--warning)"
                         [hint]="d.pendingOrders + ' pending · ' + d.refundedOrders + ' refunded'" />
        </div>

        <div class="split">
          <section class="card">
            <div class="card-head">
              <h2>Revenue · last 12 months</h2>
              <span class="row small muted"><i class="dot p"></i>Gross <i class="dot a"></i>Platform</span>
            </div>
            <app-bar-chart [data]="chart()" label2="Platform" ariaLabel="Monthly gross and platform revenue" />
          </section>

          <section class="card">
            <div class="card-head"><h2>Users by role</h2><a routerLink="/admin/users" class="small">Manage</a></div>
            @for (r of roles(); track r.name) {
              <div class="role">
                <div class="row"><strong>{{ r.name }}</strong><span class="spacer"></span><span class="muted small">{{ r.count }}</span></div>
                <div class="progress"><span [style.width.%]="r.pct"></span></div>
              </div>
            }
            <div class="divider" style="margin:14px 0"></div>
            <div class="kv"><span class="muted">Instructor earnings</span><strong>{{ d.instructorEarnings | money }}</strong></div>
            <div class="kv"><span class="muted">Draft courses</span><strong>{{ d.draftCourses }}</strong></div>
          </section>
        </div>

        <div class="grid grid-2">
          <section class="card">
            <div class="card-head"><h2>Top-selling courses</h2><a routerLink="/admin/courses" class="small">All courses</a></div>
            @for (c of d.topCourses; track c.courseId; let i = $index) {
              <div class="kv">
                <span class="row" style="min-width:0"><span class="rank">{{ i + 1 }}</span>
                  <span class="stack-sm" style="gap:0;min-width:0"><strong class="truncate">{{ c.title }}</strong><span class="faint small">{{ c.instructorName }} · {{ c.sales }} sales</span></span>
                </span>
                <strong>{{ c.gross | money }}</strong>
              </div>
            } @empty { <p class="muted small">No sales yet.</p> }
          </section>

          <section class="card pad-0">
            <div class="card-head" style="padding:20px 20px 0"><h2>Recent orders</h2><a routerLink="/admin/orders" class="small">All orders</a></div>
            <div class="table-wrap">
              <table class="table">
                <tbody>
                  @for (o of d.recentOrders; track o.reference) {
                    <tr>
                      <td><span class="mono small">{{ o.reference }}</span><br /><span class="faint small">{{ o.buyerEmail }}</span></td>
                      <td><span class="badge" [class]="'badge ' + (o.status | tone)">{{ o.status }}</span></td>
                      <td class="right strong">{{ o.total | money: o.currency }}</td>
                    </tr>
                  } @empty { <tr><td class="muted">No orders yet.</td></tr> }
                </tbody>
              </table>
            </div>
          </section>
        </div>
      </div>
    } @else {
      <div class="grid grid-4">@for (i of [1,2,3,4]; track i) { <div class="skeleton" style="height:96px"></div> }</div>
    }
  `,
  styles: [`
    .dot { width: 10px; height: 10px; border-radius: 3px; display: inline-block; }
    .dot.p { background: var(--primary); } .dot.a { background: var(--accent); margin-left: 8px; }
    .role { display: flex; flex-direction: column; gap: 6px; margin-bottom: 14px; }
    .rank { width: 26px; height: 26px; border-radius: 8px; display: grid; place-items: center; flex: none; font-weight: 700; font-size: .8rem;
      background: var(--primary-soft); color: var(--primary); }
  `],
})
export class AdminDashboardComponent {
  protected readonly d = signal<AdminDashboard | null>(null);
  protected readonly chart = computed(() => BarChartComponent.monthly(this.d()?.monthlyRevenue ?? [], 'gross', 'platformFee'));
  protected readonly roles = computed(() => {
    const byRole = this.d()?.usersByRole ?? {};
    const total = Math.max(1, Object.values(byRole).reduce((a, b) => a + b, 0));
    return Object.entries(byRole).map(([name, count]) => ({ name, count, pct: Math.round((count / total) * 100) }));
  });
  protected readonly money = (v: number) => formatMoney(v);

  constructor() {
    inject(AdminApi).adminDashboard().subscribe(d => this.d.set(d));
  }
}
