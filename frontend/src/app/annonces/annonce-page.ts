import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, effect, inject, input } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';

import { TrocApi } from '../api/troc-api';
import { Langue } from '../i18n/langue';
import { ErreurChargement } from '../shell/erreur-chargement';
import { TitreTraduit } from '../shell/titre-traduit';

@Component({
  selector: 'app-annonce-page',
  imports: [RouterLink, ErreurChargement],
  template: `
    <p><a routerLink="/annonces">{{ langue.t('annonces.retour') }}</a></p>
    @if (annonce.hasValue()) {
      @let a = annonce.value();
      <article class="etiquette fiche">
        <p class="cote" aria-hidden="true">{{ a.categorie.replaceAll('_', ' ') }} · {{ a.id.slice(0, 8) }}</p>
        <h1 tabindex="-1">{{ a.titre }}</h1>
        <dl>
          <div>
            <dt>{{ langue.t('annonces.categorie') }}</dt>
            <dd>{{ libelle('categorie.' + a.categorie) }}</dd>
          </div>
          <div>
            <dt>{{ langue.t('annonces.type') }}</dt>
            <dd><span class="tampon" [class.don]="a.type === 'DON'">{{ libelle('type.' + a.type) }}</span></dd>
          </div>
          <div>
            <dt>{{ langue.t('annonces.etat') }}</dt>
            <dd>{{ libelle('etat.' + a.etat) }}</dd>
          </div>
        </dl>
        <p class="description">{{ a.description }}</p>
        @if (a.contrepartie) {
          <p>{{ langue.t('annonces.contrepartie', { contrepartie: a.contrepartie }) }}</p>
        }
        <p class="aide">{{ langue.t('annonces.publieeLe', { date: langue.date(a.publieeLe) }) }}</p>
      </article>
    } @else {
      <h1 tabindex="-1">{{ langue.t('titre.annonce') }}</h1>
      @if (introuvable()) {
        <p>{{ langue.t('annonces.introuvable') }}</p>
      } @else if (annonce.error()) {
        <app-erreur-chargement (reessayer)="annonce.reload()" />
      } @else {
        <p>{{ langue.t('app.chargement') }}</p>
      }
    }
  `,
  styles: `
    .fiche {
      max-width: 48rem;
      padding: 1.5rem 1.5rem 1.5rem 2.2rem;
    }
    h1 {
      overflow-wrap: anywhere;
    }
    dl {
      display: flex;
      flex-wrap: wrap;
      gap: 0.75rem 2rem;
      margin: 0 0 1.25rem;
    }
    dt {
      font-family: var(--police-cote);
      font-size: 0.8125rem;
      letter-spacing: 0.08em;
      text-transform: uppercase;
      color: var(--encre-douce);
    }
    dd {
      margin: 0;
      font-weight: 600;
    }
    .description {
      white-space: pre-line;
      overflow-wrap: anywhere;
    }
  `,
})
export class AnnoncePage {
  private readonly api = inject(TrocApi);
  protected readonly langue = inject(Langue);

  readonly id = input.required<string>();

  protected readonly annonce = rxResource({ params: () => this.id(), stream: ({ params }) => this.api.annonce(params) });

  protected readonly introuvable = computed(() => {
    const erreur = this.annonce.error();
    return erreur instanceof HttpErrorResponse && erreur.status === 404;
  });

  constructor() {
    const titre = inject(TitreTraduit);
    effect(() => {
      if (this.annonce.hasValue()) {
        titre.preciser(this.annonce.value().titre);
      }
    });
  }

  protected libelle(cle: string): string {
    return this.langue.t(cle as Parameters<Langue['t']>[0]);
  }
}
