import { Component, inject, output } from '@angular/core';

import { Langue } from '../i18n/langue';

/** Panne d'un service : message annoncé immédiatement (role="alert") et action pour réessayer. */
@Component({
  selector: 'app-erreur-chargement',
  template: `
    <div class="alerte" role="alert">
      <p>{{ langue.t('app.erreur') }}</p>
      <button type="button" class="secondaire" (click)="reessayer.emit()">{{ langue.t('app.reessayer') }}</button>
    </div>
  `,
})
export class ErreurChargement {
  protected readonly langue = inject(Langue);
  readonly reessayer = output<void>();
}
