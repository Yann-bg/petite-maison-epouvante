import { Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AnnonceAModerer, AnnoncePublique } from '../api/modeles';
import { Langue } from '../i18n/langue';

/**
 * Étiquette de vidéoclub : une annonce en résumé. La cote (catégorie et début de l'identifiant) est purement
 * visuelle et masquée aux lecteurs d'écran, qui ont déjà la catégorie en clair.
 */
@Component({
  selector: 'app-etiquette-annonce',
  imports: [RouterLink],
  template: `
    @let a = annonce();
    <article class="etiquette">
      <p class="cote" aria-hidden="true">{{ cote() }}</p>
      <h2>
        @if (lien()) {
          <a [routerLink]="['/annonces', a.id]">{{ a.titre }}</a>
        } @else {
          {{ a.titre }}
        }
      </h2>
      <p class="caracteristiques">
        <span class="tampon" [class.don]="a.type === 'DON'">{{ t('type.' + a.type) }}</span>
        {{ t('categorie.' + a.categorie) }} · {{ t('etat.' + a.etat) }}
      </p>
      @if (complete()) {
        <p class="description">{{ a.description }}</p>
      }
      @if (a.contrepartie) {
        <p>{{ t('annonces.contrepartie', { contrepartie: a.contrepartie }) }}</p>
      }
      <p class="aide date">{{ dateLisible() }}</p>
      <ng-content />
    </article>
  `,
  styles: `
    :host {
      display: block;
      height: 100%;
    }
    h2 {
      font-size: 1.5rem;
      line-height: 1.15;
      overflow-wrap: anywhere;
    }
    h2 a {
      color: var(--ivoire);
      text-decoration-color: color-mix(in srgb, var(--or) 50%, transparent);
    }
    h2 a:hover {
      color: var(--or);
    }
    .caracteristiques {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0.5rem 0.75rem;
      color: var(--ivoire-doux);
    }
    .description {
      white-space: pre-line;
      overflow-wrap: anywhere;
    }
    .date {
      margin-top: auto;
      padding-top: 0.75rem;
      font-family: var(--police-cote);
      font-size: 0.8125rem;
      letter-spacing: 0.04em;
    }
  `,
})
export class EtiquetteAnnonce {
  private readonly langue = inject(Langue);

  readonly annonce = input.required<AnnoncePublique | AnnonceAModerer>();
  /** Titre en lien vers le détail (catalogue) ou en texte simple (modération). */
  readonly lien = input(true);
  /** Affiche la description entière (modération : le modérateur juge tout le contenu). */
  readonly complete = input(false);

  protected readonly cote = computed(() => `${this.annonce().categorie.replaceAll('_', ' ')} · ${this.annonce().id.slice(0, 8)}`);

  protected readonly dateLisible = computed(() => {
    const a = this.annonce();
    return 'publieeLe' in a
      ? this.langue.t('annonces.publieeLe', { date: this.langue.date(a.publieeLe) })
      : this.langue.t('moderation.proposeeLe', { date: this.langue.date(a.creeLe) });
  });

  /** Clés construites depuis des énumérations fermées, toutes présentes dans les deux langues (test traductions). */
  protected t(cle: string, parametres?: Record<string, string>): string {
    return this.langue.t(cle as Parameters<Langue['t']>[0], parametres);
  }
}
