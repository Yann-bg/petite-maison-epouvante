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
      justify-content: center;
      gap: 0.75rem 1.5rem;
      margin-top: 2.5rem;
      padding-top: 1.5rem;
      border-top: var(--filet);
    }
    .position {
      margin: 0;
      font-family: var(--police-cote);
      letter-spacing: 0.1em;
      text-transform: uppercase;
      font-size: 0.875rem;
      color: var(--ivoire-doux);
    }
    a {
      display: inline-flex;
      align-items: center;
      min-height: 2.75rem;
      padding: 0 1.1rem;
      font-weight: 700;
      text-decoration: none;
      color: var(--or);
      border: 1px solid color-mix(in srgb, var(--or) 55%, transparent);
      border-radius: var(--arrondi);
      transition: background var(--transition), color var(--transition);
    }
    a:hover {
      color: var(--ivoire);
      background: color-mix(in srgb, var(--or) 12%, transparent);
    }
  `,
})
export class Pagination {
  protected readonly langue = inject(Langue);
  readonly page = input.required<number>();
  readonly pages = input.required<number>();
}
