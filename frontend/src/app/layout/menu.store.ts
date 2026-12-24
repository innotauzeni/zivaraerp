import { Injectable, inject, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { ApiService } from '../core/api.service';
import { MenuSection } from '../core/models';

/** The signed-in user's sidebar, built by the API from their roles (role_menus) and permissions. */
@Injectable({ providedIn: 'root' })
export class MenuStore {
  private api = inject(ApiService);
  readonly sections = signal<MenuSection[]>([]);

  load(): Observable<MenuSection[]> {
    return this.api.get<MenuSection[]>('/menus/me').pipe(tap(s => this.sections.set(s)));
  }

  clear() { this.sections.set([]); }
}
