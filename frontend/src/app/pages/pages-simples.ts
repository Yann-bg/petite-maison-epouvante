import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';

import { Langue } from '../i18n/langue';

@Component({
  selector: 'app-introuvable-page',
  imports: [RouterLink],
  template: `
    <header class="carton">
      <h1 tabindex="-1">{{ langue.t('titre.introuvable') }}</h1>
      <p class="intro">{{ langue.t('introuvable.texte') }}</p>
      <p><a routerLink="/">{{ langue.t('retour.accueil') }}</a></p>
    </header>
  `,
})
export class IntrouvablePage {
  protected readonly langue = inject(Langue);
}

@Component({
  selector: 'app-acces-refuse-page',
  imports: [RouterLink],
  template: `
    <header class="carton">
      <h1 tabindex="-1">{{ langue.t('titre.refuse') }}</h1>
      <p class="intro">{{ langue.t('refuse.texte') }}</p>
      <p><a routerLink="/">{{ langue.t('retour.accueil') }}</a></p>
    </header>
  `,
})
export class AccesRefusePage {
  protected readonly langue = inject(Langue);
}
