import { Component, inject, linkedSignal, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';

import { CATEGORIES, Categorie } from '../api/modeles';
import { NotificationsApi } from '../api/notifications-api';
import { Langue } from '../i18n/langue';
import { CleTexte } from '../i18n/traductions';
import { Annonceur } from '../shell/annonceur';
import { ErreurChargement } from '../shell/erreur-chargement';

@Component({
  selector: 'app-centres-page',
  imports: [ErreurChargement],
  template: `
    <header class="carton">
      <h1 tabindex="-1">{{ langue.t('titre.centres') }}</h1>
      <p class="intro">{{ langue.t('centres.intro') }}</p>
    </header>

    @if (centres.error()) {
      <app-erreur-chargement (reessayer)="centres.reload()" />
    } @else if (centres.hasValue()) {
      <form (submit)="enregistrer($event)">
        <fieldset>
          <legend>{{ langue.t('centres.legende') }}</legend>
          <ul class="liste-nue cases">
            @for (categorie of categories; track categorie) {
              <li>
                <input type="checkbox" [id]="'centre-' + categorie" [value]="categorie" [checked]="selection().has(categorie)"
                  (change)="basculer(categorie)" />
                <label [for]="'centre-' + categorie">{{ libelle(categorie) }}</label>
              </li>
            }
          </ul>
        </fieldset>
        @if (etat() === 'echec') {
          <div class="alerte" role="alert"><p>{{ langue.t('app.erreur') }}</p></div>
        } @else if (etat() === 'enregistre') {
          <p class="succes">{{ langue.t('centres.enregistres') }}</p>
        }
        <button type="submit" [disabled]="etat() === 'envoi'">{{ langue.t('centres.enregistrer') }}</button>
      </form>
    } @else {
      <p class="chargement">{{ langue.t('app.chargement') }}</p>
    }
  `,
  styles: `
    form {
      max-width: 48rem;
    }
    fieldset {
      border: var(--filet);
      border-radius: var(--arrondi);
      padding: 1.25rem clamp(1rem, 0.5rem + 2vw, 1.75rem) 1.5rem;
      margin: 0 0 1.5rem;
      background: var(--anthracite);
      box-shadow: var(--ombre);
    }
    legend {
      font-family: var(--police-cote);
      font-size: 0.8125rem;
      letter-spacing: 0.14em;
      text-transform: uppercase;
      color: var(--or);
      padding: 0 0.5rem;
    }
    /* Une tuile par catégorie ; la tuile cochée prend le filet or */
    .cases {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(100%, 13rem), 1fr));
      gap: 0.75rem;
    }
    .cases li {
      display: flex;
      align-items: center;
      gap: 0.7rem;
      min-height: 3rem;
      padding: 0.5rem 0.9rem;
      background: var(--carte);
      border: 1px solid color-mix(in srgb, var(--ivoire-doux) 45%, transparent);
      border-radius: var(--arrondi);
      transition: border-color var(--transition), background var(--transition);
    }
    .cases li:hover {
      border-color: var(--or);
    }
    .cases li:has(input:checked) {
      border-color: var(--or);
      background: color-mix(in srgb, var(--or) 10%, var(--carte));
    }
    label {
      flex: 1;
      margin: 0;
      cursor: pointer;
    }
    .succes,
    .alerte {
      margin-bottom: 1.25rem;
    }
  `,
})
export class CentresPage {
  private readonly api = inject(NotificationsApi);
  private readonly annonceur = inject(Annonceur);
  protected readonly langue = inject(Langue);
  protected readonly categories = CATEGORIES;

  protected readonly centres = rxResource({ stream: () => this.api.centresInteret() });
  protected readonly selection = linkedSignal<ReadonlySet<Categorie>>(() =>
    this.centres.hasValue() ? new Set(this.centres.value().categories) : new Set(),
  );
  protected readonly etat = signal<'repos' | 'envoi' | 'enregistre' | 'echec'>('repos');

  protected basculer(categorie: Categorie): void {
    this.etat.set('repos');
    this.selection.update((actuelle) => {
      const suivante = new Set(actuelle);
      if (!suivante.delete(categorie)) {
        suivante.add(categorie);
      }
      return suivante;
    });
  }

  protected enregistrer(evenement: Event): void {
    evenement.preventDefault();
    this.etat.set('envoi');
    // Ordre stable de la liste fermée, quel que soit l'ordre des clics
    const choisies = CATEGORIES.filter((categorie) => this.selection().has(categorie));
    this.api.enregistrerCentresInteret(choisies).subscribe({
      next: () => {
        this.etat.set('enregistre');
        this.annonceur.annoncer(this.langue.t('centres.enregistres'));
      },
      error: () => this.etat.set('echec'),
    });
  }

  protected libelle(categorie: Categorie): string {
    return this.langue.t(`categorie.${categorie}` as CleTexte);
  }
}
