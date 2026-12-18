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
    <p class="retour"><a routerLink="/annonces">{{ langue.t('annonces.retour') }}</a></p>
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
          <p class="contrepartie">{{ langue.t('annonces.contrepartie', { contrepartie: a.contrepartie }) }}</p>
        }
        <p class="aide date">{{ langue.t('annonces.publieeLe', { date: langue.date(a.publieeLe) }) }}</p>
      </article>
    } @else {
      <h1 tabindex="-1">{{ langue.t('titre.annonce') }}</h1>
      @if (introuvable()) {
        <p class="vide">{{ langue.t('annonces.introuvable') }}</p>
      } @else if (annonce.error()) {
        <app-erreur-chargement (reessayer)="annonce.reload()" />
      } @else {
        <p class="chargement">{{ langue.t('app.chargement') }}</p>
      }
    }
  `,
  styles: `
    .retour a {
      font-family: var(--police-cote);
      font-size: 0.875rem;
      letter-spacing: 0.1em;
      text-transform: uppercase;
    }
    .fiche {
      max-width: 52rem;
      padding: clamp(1.5rem, 1rem + 2vw, 2.5rem) clamp(1.25rem, 1rem + 2vw, 2.75rem) clamp(1.5rem, 1rem + 2vw, 2.5rem) 2.6rem;
    }
    h1 {
      overflow-wrap: anywhere;
    }
    /* Fiche technique : cases séparées par des filets, comme le dos d'une jaquette. Le filet du premier
       élément de chaque ligne est décalé hors du cadre et masqué : le repli reste propre sur mobile. */
    dl {
      display: flex;
      flex-wrap: wrap;
      overflow: hidden;
      margin: 0.5rem 0 1.75rem;
      border-block: var(--filet);
    }
    dl > div {
      flex: 1 1 10rem;
      margin-left: -1px;
      padding: 0.85rem 1rem;
      border-left: var(--filet);
    }
    dt {
      font-family: var(--police-cote);
      font-size: 0.8125rem;
      letter-spacing: 0.14em;
      text-transform: uppercase;
      color: var(--or);
      margin-bottom: 0.3rem;
    }
    dd {
      margin: 0;
      font-weight: 700;
    }
    .description {
      font-size: 1.0625rem;
      white-space: pre-line;
      overflow-wrap: anywhere;
    }
    .contrepartie {
      border-left: 3px solid var(--or);
      padding-left: 0.85rem;
      font-style: italic;
    }
    .date {
      font-family: var(--police-cote);
      font-size: 0.8125rem;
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
