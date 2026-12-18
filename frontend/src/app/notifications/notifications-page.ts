import { Component, Injector, afterNextRender, computed, effect, inject, input } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';

import { Notification } from '../api/modeles';
import { NotificationsApi } from '../api/notifications-api';
import { Langue } from '../i18n/langue';
import { CleTexte } from '../i18n/traductions';
import { ErreurChargement } from '../shell/erreur-chargement';
import { numeroDePage } from '../shell/numeros';
import { Pagination } from '../shell/pagination';
import { CompteurNotifications } from './compteur-notifications';

@Component({
  selector: 'app-notifications-page',
  imports: [RouterLink, Pagination, ErreurChargement],
  template: `
    <header class="carton">
      <h1 tabindex="-1">{{ langue.t('titre.notifications') }}</h1>
    </header>

    @if (notifications.error()) {
      <app-erreur-chargement (reessayer)="notifications.reload()" />
    } @else if (notifications.hasValue()) {
      @let resultat = notifications.value();
      @if (resultat.total === 0) {
        <p class="vide">{{ langue.t('notifications.aucune') }}</p>
      } @else {
        <p class="resume">{{ langue.t('notifications.resume', { total: resultat.total, nonLues: resultat.nonLues }) }}</p>
        <ul class="liste-nue fil">
          @for (n of resultat.contenu; track n.id) {
            <li>
              <article [id]="'notification-' + n.id" tabindex="-1" [class.non-lue]="!n.lue">
                <p class="statut">{{ langue.t(n.lue ? 'notifications.lue' : 'notifications.nonLue') }}</p>
                <h2><a [routerLink]="['/annonces', n.idAnnonce]">{{ langue.t('notifications.nouvelle', { titre: n.titre }) }}</a></h2>
                <p class="aide date">{{ libelle(n) }} · {{ langue.t('notifications.recueLe', { date: langue.date(n.creeeLe) }) }}</p>
                @if (!n.lue) {
                  <button type="button" class="secondaire" (click)="marquerLue(n)">
                    {{ langue.t('notifications.marquer', { titre: n.titre }) }}
                  </button>
                }
              </article>
            </li>
          }
        </ul>
        <app-pagination [page]="resultat.page + 1" [pages]="resultat.pages" />
      }
    } @else {
      <p class="chargement">{{ langue.t('app.chargement') }}</p>
    }
  `,
  styles: `
    .resume {
      font-family: var(--police-cote);
      font-size: 0.875rem;
      letter-spacing: 0.08em;
      text-transform: uppercase;
      color: var(--or);
    }
    .fil {
      display: grid;
      gap: 1rem;
      max-width: 50rem;
    }
    /* Lettre reçue : la notification non lue porte un cachet rouge et un filet vif */
    article {
      position: relative;
      background: var(--carte);
      border: 1px solid color-mix(in srgb, var(--ivoire-doux) 25%, transparent);
      border-left: 4px solid color-mix(in srgb, var(--ivoire-doux) 45%, transparent);
      border-radius: 0 var(--arrondi) var(--arrondi) 0;
      padding: 1rem 1.25rem;
      box-shadow: var(--ombre);
      transition: border-color var(--transition);
    }
    article.non-lue {
      border-left-color: var(--sang-clair);
      background: linear-gradient(90deg, color-mix(in srgb, var(--sang) 12%, var(--carte)), var(--carte) 45%);
    }
    article:focus {
      outline: 3px solid var(--flamme);
      outline-offset: 2px;
    }
    h2 {
      font-size: 1.35rem;
      overflow-wrap: anywhere;
    }
    h2 a {
      color: var(--ivoire);
    }
    h2 a:hover {
      color: var(--or);
    }
    article:not(.non-lue) h2 a {
      color: var(--ivoire-doux);
    }
    .statut {
      display: inline-flex;
      align-items: center;
      gap: 0.45rem;
      font-family: var(--police-cote);
      font-size: 0.8125rem;
      letter-spacing: 0.12em;
      text-transform: uppercase;
      margin: 0 0 0.35rem;
      color: var(--ivoire-doux);
    }
    .non-lue .statut {
      color: var(--sang-clair);
      font-weight: 700;
    }
    .non-lue .statut::before {
      content: '';
      width: 0.6rem;
      height: 0.6rem;
      border-radius: 50%;
      background: var(--sang-clair);
    }
    .date {
      font-family: var(--police-cote);
      font-size: 0.8125rem;
    }
    button {
      margin-top: 0.75rem;
    }
  `,
})
export class NotificationsPage {
  private readonly api = inject(NotificationsApi);
  private readonly compteur = inject(CompteurNotifications);
  private readonly injector = inject(Injector);
  protected readonly langue = inject(Langue);

  readonly page = input<string>();
  private readonly numero = computed(() => numeroDePage(this.page()));

  protected readonly notifications = rxResource({
    params: () => ({ page: this.numero() - 1, taille: 20 }),
    stream: ({ params }) => this.api.notifications(params),
  });

  constructor() {
    effect(() => {
      if (this.notifications.hasValue()) {
        this.compteur.definir(this.notifications.value().nonLues);
      }
    });
  }

  protected marquerLue(notification: Notification): void {
    this.api.marquerLue(notification.id).subscribe({
      next: () => {
        this.notifications.update((page) =>
          page && {
            ...page,
            nonLues: Math.max(0, page.nonLues - 1),
            contenu: page.contenu.map((n) => (n.id === notification.id ? { ...n, lue: true } : n)),
          },
        );
        // Le bouton disparaît : le focus reste sur la notification traitée
        afterNextRender(() => document.getElementById(`notification-${notification.id}`)?.focus(), { injector: this.injector });
      },
      // 404 (supprimée) ou panne : la liste rechargée montre l'état réel
      error: () => this.notifications.reload(),
    });
  }

  protected libelle(notification: Notification): string {
    return this.langue.t(`categorie.${notification.categorie}` as CleTexte);
  }
}
