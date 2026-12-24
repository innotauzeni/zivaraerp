import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { UI } from '../shared/ui';

@Component({
  selector: 'app-not-found-page',
  imports: [RouterLink, ...UI],
  template: `
    <div class="card">
      <app-empty icon="compass" title="Page not found" text="The page you are looking for doesn't exist or was moved.">
        <a class="btn btn-primary" routerLink="/dashboard">Go to dashboard</a>
      </app-empty>
    </div>
  `,
})
export class NotFoundPage {}
