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
    <h1 tabindex="-1">{{ langue.t('titre.centres') }}</h1>
    <p class="intro">{{ langue.t('centres.intro') }}</p>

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
      <p>{{ langue.t('app.chargement') }}</p>
    }
  `,
  styles: `
    fieldset {
      border: 1px solid var(--encre-douce);
      padding: 1rem 1.25rem;
      margin: 0 0 1.25rem;
      max-width: 40rem;
      background: var(--carte);
    }
    legend {
      font-weight: 600;
      padding: 0 0.35rem;
    }
    .cases {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(12rem, 1fr));
      gap: 0.25rem 1rem;
    }
    .cases li {
      display: flex;
      align-items: center;
      gap: 0.5rem;
      min-height: 2.75rem;
    }
    input {
      width: 1.25rem;
      height: 1.25rem;
      margin: 0;
      accent-color: var(--sang);
    }
    label {
      margin: 0;
      font-weight: 400;
    }
    .succes {
      max-width: 40rem;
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
