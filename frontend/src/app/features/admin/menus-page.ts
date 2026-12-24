import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable, forkJoin } from 'rxjs';
import { MenuModule, MenuSection, Permission, Submodule } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { AdminApi } from '../../data/admin.api';
import { MenuStore } from '../../layout/menu.store';
import { UI } from '../../shared/ui';

type Kind = 'section' | 'module' | 'submodule';
interface Editor { kind: Kind; id?: number; parentId?: number; form: Record<string, any>; }

/** Sidebar builder: sections → items (system modules) → sub-items. Assign items to roles on the Roles page. */
@Component({
  selector: 'app-menus-page',
  imports: [FormsModule, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Administration" title="Menus" subtitle="Build the sidebar. Which roles see an item is set on Roles & permissions.">
        <button class="btn btn-primary" (click)="edit('section')"><app-icon name="plus" /> New section</button>
      </app-page-header>

      @for (s of tree(); track s.id) {
        <section class="card pad-0">
          <header class="sec">
            <i class="dot" [style.background]="s.color"></i>
            <h3>{{ s.name }}</h3>
            <span class="faint small">order {{ s.sortOrder }}</span>
            @if (!s.status) { <span class="badge danger">hidden</span> }
            <span class="spacer"></span>
            <button class="btn btn-ghost btn-sm" (click)="edit('module', undefined, s.id)"><app-icon name="plus" [size]="14" /> Item</button>
            <button class="btn btn-ghost btn-icon btn-sm" (click)="edit('section', s)" aria-label="Edit"><app-icon name="pencil" [size]="16" /></button>
            <button class="btn btn-ghost btn-icon btn-sm" (click)="remove('section', s.id, s.name)" aria-label="Delete"><app-icon name="trash-2" [size]="16" /></button>
          </header>
          @for (m of s.children; track m.id) {
            <div class="item">
              <span class="ic"><app-icon [name]="m.icon" [size]="18" /></span>
              <div class="stack-sm" style="gap:0;flex:1;min-width:0">
                <strong>{{ m.name }} @if (!m.active) { <span class="badge danger">inactive</span> }</strong>
                <span class="faint small mono">/{{ m.slugname }}{{ m.accessName ? ' · requires ' + m.accessName : '' }}</span>
              </div>
              <button class="btn btn-ghost btn-sm" (click)="edit('submodule', undefined, m.id)"><app-icon name="plus" [size]="14" /> Sub-item</button>
              <button class="btn btn-ghost btn-icon btn-sm" (click)="edit('module', m)" aria-label="Edit"><app-icon name="pencil" [size]="16" /></button>
              <button class="btn btn-ghost btn-icon btn-sm" (click)="remove('module', m.id, m.name)" aria-label="Delete"><app-icon name="trash-2" [size]="16" /></button>
            </div>
            @for (sub of m.children; track sub.id) {
              <div class="item sub">
                <span class="ic"><app-icon [name]="sub.icon" [size]="16" /></span>
                <div class="stack-sm" style="gap:0;flex:1;min-width:0">
                  <span>{{ sub.name }} @if (!sub.active) { <span class="badge danger">inactive</span> }</span>
                  <span class="faint small mono">{{ sub.route }}{{ sub.accessName ? ' · requires ' + sub.accessName : '' }}</span>
                </div>
                <button class="btn btn-ghost btn-icon btn-sm" (click)="edit('submodule', sub)" aria-label="Edit"><app-icon name="pencil" [size]="16" /></button>
                <button class="btn btn-ghost btn-icon btn-sm" (click)="remove('submodule', sub.id, sub.name)" aria-label="Delete"><app-icon name="trash-2" [size]="16" /></button>
              </div>
            }
          }
        </section>
      }
    </div>

    <app-modal [title]="title()" [open]="!!editor()" (closed)="editor.set(null)" [width]="520">
      @if (editor(); as e) {
        <form class="form-grid" (ngSubmit)="save(e)" #f="ngForm">
          <div class="field full"><label for="n">Name</label><input id="n" class="input" name="name" [(ngModel)]="e.form['name']" required maxlength="100" /></div>
          @if (e.kind === 'section') {
            <div class="field"><label for="c">Colour</label><input id="c" class="input" type="color" name="color" [(ngModel)]="e.form['color']" /></div>
            <label class="check" style="align-self:end;padding-bottom:10px"><input type="checkbox" name="status" [(ngModel)]="e.form['status']" /> Visible</label>
          } @else {
            @if (e.kind === 'module') {
              <div class="field full"><label for="s">Route (slugname)</label>
                <input id="s" class="input mono" name="slugname" [(ngModel)]="e.form['slugname']" required placeholder="admin/reports" />
                <span class="hint">The front-end path, without the leading slash.</span></div>
            } @else {
              <div class="field full"><label for="r">Route</label>
                <input id="r" class="input mono" name="route" [(ngModel)]="e.form['route']" required placeholder="/instructor/courses/new" /></div>
            }
            <div class="field"><label for="i">Icon</label>
              <div class="row"><input id="i" class="input" name="icon" [(ngModel)]="e.form['icon']" placeholder="book-open" />
                <span class="ic"><app-icon [name]="e.form['icon'] || 'circle'" /></span></div>
              <span class="hint">Any <a href="https://lucide.dev/icons" target="_blank" rel="noopener">Lucide</a> name used in the app.</span></div>
            <div class="field"><label for="a">Required permission</label>
              <select id="a" class="select" name="accessName" [(ngModel)]="e.form['accessName']">
                <option [ngValue]="null">None (role access only)</option>
                @for (p of permissions(); track p.id) { <option [ngValue]="p.name">{{ p.name }}</option> }
              </select></div>
            <label class="check full"><input type="checkbox" name="active" [(ngModel)]="e.form['active']" /> Active</label>
          }
          <div class="field"><label for="o">Sort order</label><input id="o" class="input" type="number" name="sortOrder" [(ngModel)]="e.form['sortOrder']" /></div>
          <div class="full row"><span class="spacer"></span>
            <button class="btn btn-ghost" type="button" (click)="editor.set(null)">Cancel</button>
            <button class="btn btn-primary" type="submit" [disabled]="f.invalid">Save</button>
          </div>
        </form>
      }
    </app-modal>
  `,
  styles: [`
    .sec { display: flex; align-items: center; gap: 10px; padding: 14px 16px; background: var(--surface-2); border-bottom: 1px solid var(--border); }
    .dot { width: 10px; height: 10px; border-radius: 50%; }
    .item { display: flex; align-items: center; gap: 12px; padding: 12px 16px; border-bottom: 1px solid var(--border); }
    .item:last-child { border-bottom: 0; }
    .item.sub { padding-left: 52px; }
    .ic { width: 34px; height: 34px; border-radius: 10px; display: grid; place-items: center; flex: none; background: var(--primary-soft); color: var(--primary); }
  `],
})
export class MenusPage {
  private api = inject(AdminApi);
  private toast = inject(ToastService);
  private menu = inject(MenuStore);
  protected readonly tree = signal<MenuSection[]>([]);
  protected readonly permissions = signal<Permission[]>([]);
  protected readonly editor = signal<Editor | null>(null);

  constructor() {
    forkJoin([this.api.menuTree(), this.api.permissions()]).subscribe(([t, p]) => { this.tree.set(t); this.permissions.set(p); });
  }

  protected title() {
    const e = this.editor();
    if (!e) return '';
    const noun = { section: 'section', module: 'menu item', submodule: 'sub-item' }[e.kind];
    return `${e.id ? 'Edit' : 'New'} ${noun}`;
  }

  protected edit(kind: Kind, item?: MenuSection | MenuModule | Submodule, parentId?: number) {
    const defaults: Record<Kind, Record<string, any>> = {
      section: { name: '', color: '#5b4cf0', sortOrder: this.tree().length + 1, status: true },
      module: { name: '', slugname: '', icon: 'circle', description: null, accessName: null, sortOrder: 1, active: true, sectionModuleId: parentId },
      submodule: { name: '', route: '', icon: 'circle', accessName: null, sortOrder: 1, active: true, moduleId: parentId },
    };
    this.editor.set({ kind, id: item?.id, parentId, form: item ? { ...item } : defaults[kind] });
  }

  protected save(e: Editor) {
    const { children, id, ...body } = e.form;
    const req: Observable<unknown> = e.kind === 'section' ? this.api.saveSection(body, e.id)
      : e.kind === 'module' ? this.api.saveModule(body, e.id)
      : this.api.saveSubmodule(body, e.id);
    req.subscribe(() => { this.editor.set(null); this.toast.success('Menu saved'); this.reload(); });
  }

  protected remove(kind: Kind, id: number, name: string) {
    if (!confirm(`Delete "${name}"?`)) return;
    const req: Observable<unknown> = kind === 'section' ? this.api.deleteSection(id) : kind === 'module' ? this.api.deleteModule(id) : this.api.deleteSubmodule(id);
    req.subscribe(() => { this.toast.success('Deleted'); this.reload(); });
  }

  /** Refresh this page and the live sidebar. */
  private reload() {
    this.api.menuTree().subscribe(t => this.tree.set(t));
    this.menu.load().subscribe();
  }
}
