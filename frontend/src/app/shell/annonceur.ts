import { Injectable, signal } from '@angular/core';

/**
 * Messages de statut pour les lecteurs d'écran (RGAA 7.5), rendus dans une zone aria-live unique du shell.
 * Un lecteur d'écran ne relit pas un texte inchangé : le même message est donc vidé puis reposé.
 */
@Injectable({ providedIn: 'root' })
export class Annonceur {
  private readonly texte = signal('');
  readonly message = this.texte.asReadonly();

  annoncer(message: string): void {
    if (this.texte() !== message) {
      this.texte.set(message);
      return;
    }
    this.texte.set('');
    setTimeout(() => this.texte.set(message));
  }
}
