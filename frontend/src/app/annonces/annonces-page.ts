import { Component, computed, inject, input } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';

import { CATEGORIES, Categorie } from '../api/modeles';
import { TrocApi } from '../api/troc-api';
import { Langue } from '../i18n/langue';
import { ErreurChargement } from '../shell/erreur-chargement';
import { numeroDePage } from '../shell/numeros';
import { Pagination } from '../shell/pagination';
import { EtiquetteAnnonce } from './etiquette-annonce';

const TAILLE = 12;

@Component({
  selector: 'app-annonces-page',
  imports: [EtiquetteAnnonce, Pagination, ErreurChargement],
  templateUrl: './annonces-page.html',
  styleUrl: './annonces-page.css',
})
export class AnnoncesPage {
  private readonly api = inject(TrocApi);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  protected readonly langue = inject(Langue);
  protected readonly categories = CATEGORIES;

  /** Paramètres d'adresse (?categorie=FILMS&page=2), liés par withComponentInputBinding. */
  readonly categorie = input<string>();
  readonly page = input<string>();

  protected readonly categorieChoisie = computed<Categorie | null>(() => {
    const valeur = this.categorie();
    return CATEGORIES.find((c) => c === valeur) ?? null;
  });
  protected readonly numero = computed(() => numeroDePage(this.page()));

  protected readonly annonces = rxResource({
    params: () => ({ categorie: this.categorieChoisie(), page: this.numero() - 1, taille: TAILLE }),
    stream: ({ params }) => this.api.annonces(params),
  });

  protected filtrer(evenement: Event, valeur: string): void {
    evenement.preventDefault();
    // Nouvelle recherche : retour à la première page
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { categorie: CATEGORIES.some((c) => c === valeur) ? valeur : null },
    });
  }

  protected libelleCategorie(categorie: Categorie | 'TOUTES'): string {
    return this.langue.t(`categorie.${categorie}`);
  }
}
