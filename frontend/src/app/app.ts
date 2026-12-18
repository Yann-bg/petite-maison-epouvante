import { DOCUMENT } from '@angular/common';
import { Component, DestroyRef, afterNextRender, inject, Injector } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, skip } from 'rxjs';

import { Session } from './auth/session';
import { Langue } from './i18n/langue';
import { CompteurNotifications } from './notifications/compteur-notifications';
import { Annonceur } from './shell/annonceur';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './app.html',
  styleUrl: './app.css',
})
export class App {
  protected readonly session = inject(Session);
  protected readonly langue = inject(Langue);
  protected readonly compteur = inject(CompteurNotifications);
  protected readonly annonceur = inject(Annonceur);
  protected readonly t = this.langue.t.bind(this.langue);

  private readonly document = inject(DOCUMENT);
  private readonly injector = inject(Injector);

  constructor() {
    // Application monopage : sans cela, le focus reste sur le lien cliqué et le lecteur d'écran ne signale
    // pas le changement de page. La première navigation (chargement) ne déplace pas le focus.
    inject(Router)
      .events.pipe(
        filter((evenement) => evenement instanceof NavigationEnd),
        skip(1),
        takeUntilDestroyed(inject(DestroyRef)),
      )
      .subscribe(() => afterNextRender(() => this.document.querySelector<HTMLElement>('main h1')?.focus(), { injector: this.injector }));
  }

  protected changerLangue(): void {
    this.langue.choisir(this.langue.courante() === 'fr' ? 'en' : 'fr');
  }
}
