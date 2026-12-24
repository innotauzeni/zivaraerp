import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Category } from '../../core/models';
import { ToastService } from '../../core/toast.service';
import { CatalogApi } from '../../data/catalog.api';
import { UI } from '../../shared/ui';

@Component({
  selector: 'app-categories-page',
  imports: [FormsModule, ...UI],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="page">
      <app-page-header eyebrow="Administration" title="Categories" subtitle="Organise the course catalog.">
        <button class="btn btn-primary" (click)="open(null)"><app-icon name="plus" /> New category</button>
      </app-page-header>

      <div class="grid grid-3">
        @for (c of categories(); track c.id) {
          <div class="card cat">
            <div class="cat-icon"><app-icon name="tags" [size]="20" /></div>
            <div class="stack-sm" style="gap:2px;flex:1;min-width:0">
              <strong>{{ c.name }}</strong>
              <span class="faint small mono">/{{ c.slug }}</span>
              @if (c.description) { <span class="muted small">{{ c.description }}</span> }
            </div>
            <div class="row" style="gap:2px">
              <button class="btn btn-ghost btn-icon btn-sm" (click)="open(c)" aria-label="Edit"><app-icon name="pencil" [size]="16" /></button>
              <button class="btn btn-ghost btn-icon btn-sm" (click)="remove(c)" aria-label="Delete"><app-icon name="trash-2" [size]="16" /></button>
            </div>
          </div>
        } @empty {
          <div class="card" style="grid-column:1/-1"><app-empty icon="tags" title="No categories" text="Instructors need at least one category to create courses." /></div>
        }
      </div>
    </div>

    <app-modal [title]="editing() ? 'Edit category' : 'New category'" [open]="modal()" (closed)="modal.set(false)" [width]="460">
      @if (modal()) {
        <form class="stack" (ngSubmit)="save()" #f="ngForm">
          <div class="field"><label for="n">Name</label><input id="n" class="input" name="name" [(ngModel)]="form.name" required maxlength="100" /></div>
          <div class="field"><label for="d">Description</label><textarea id="d" class="textarea" name="d" [(ngModel)]="form.description" maxlength="500"></textarea></div>
          <div class="row"><span class="spacer"></span><button class="btn btn-primary" type="submit" [disabled]="f.invalid">Save</button></div>
        </form>
      }
    </app-modal>
  `,
  styles: [`
    .cat { display: flex; gap: 14px; align-items: flex-start; }
    .cat-icon { width: 42px; height: 42px; border-radius: 12px; display: grid; place-items: center; flex: none; background: var(--primary-soft); color: var(--primary); }
  `],
})
export class CategoriesPage {
  private catalog = inject(CatalogApi);
  private toast = inject(ToastService);
  protected readonly categories = signal<Category[]>([]);
  protected readonly modal = signal(false);
  protected readonly editing = signal<Category | null>(null);
  protected form = { name: '', description: '' as string | null };

  constructor() { this.load(); }

  protected open(c: Category | null) {
    this.editing.set(c);
    this.form = { name: c?.name ?? '', description: c?.description ?? '' };
    this.modal.set(true);
  }

  protected save() {
    this.catalog.saveCategory({ name: this.form.name.trim(), description: this.form.description || null }, this.editing()?.id)
      .subscribe(() => { this.modal.set(false); this.toast.success('Category saved'); this.load(); });
  }

  protected remove(c: Category) {
    if (!confirm(`Delete ${c.name}?`)) return;
    this.catalog.deleteCategory(c.id).subscribe(() => { this.toast.success('Category deleted'); this.load(); });
  }

  private load() { this.catalog.categories().subscribe(c => this.categories.set(c)); }
}
