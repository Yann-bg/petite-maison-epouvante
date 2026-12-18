import { Component, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';

import { Langue } from '../i18n/langue';

/** Pagination par liens (adresse partageable, historique du navigateur) ; numéros à partir de 1. */
@Component({
  selector: 'app-pagination',
  imports: [RouterLink],
  template: `
    @if (pages() > 1) {
      <nav class="pagination" [attr.aria-label]="langue.t('pagination.nom')">
        @if (page() > 1) {
          <a [routerLink]="[]" [queryParams]="{ page: page() - 1 }" queryParamsHandling="merge" rel="prev">
            {{ langue.t('pagination.precedente') }}
          </a>
        }
        <p class="position">{{ langue.t('pagination.position', { page: page(), pages: pages() }) }}</p>
        @if (page() < pages()) {
          <a [routerLink]="[]" [queryParams]="{ page: page() + 1 }" queryParamsHandling="merge" rel="next">
            {{ langue.t('pagination.suivante') }}
          </a>
        }
      </nav>
    }
  `,
  styles: `
    .pagination {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0.5rem 1.5rem;
      margin-top: 2rem;
      padding-top: 1rem;
      border-top: 1px dashed var(--encre-douce);
    }
    .position {
      margin: 0;
      font-family: var(--police-cote);
    }
    a {
      display: inline-flex;
      align-items: center;
      min-height: 2.75rem;
      font-weight: 600;
    }
  `,
})
export class Pagination {
  protected readonly langue = inject(Langue);
  readonly page = input.required<number>();
  readonly pages = input.required<number>();
}
