import { Injectable, effect, inject, signal, untracked } from '@angular/core';

import { NotificationsApi } from '../api/notifications-api';
import { Session } from '../auth/session';

/** Nombre de notifications non lues, pour la pastille de la navigation. */
@Injectable({ providedIn: 'root' })
export class CompteurNotifications {
  private readonly api = inject(NotificationsApi);
  private readonly session = inject(Session);
  private readonly valeur = signal(0);
  readonly nonLues = this.valeur.asReadonly();

  constructor() {
    effect(() => {
      if (this.session.connecte()) {
        untracked(() => this.rafraichir());
      } else {
        this.valeur.set(0);
      }
    });
  }

  rafraichir(): void {
    // Une seule notification demandée : seul le total nonLues sert ici
    this.api.notifications({ page: 0, taille: 1 }).subscribe({
      next: (page) => this.valeur.set(page.nonLues),
      error: () => undefined, // pastille non critique : la page Notifications affiche l'erreur
    });
  }

  definir(nonLues: number): void {
    this.valeur.set(nonLues);
  }
}
