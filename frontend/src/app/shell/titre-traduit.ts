import { Injectable, effect, inject, signal } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { RouterStateSnapshot, TitleStrategy } from '@angular/router';

import { Langue } from '../i18n/langue';
import { CleTexte } from '../i18n/traductions';

/**
 * Titre de l'onglet (RGAA 8.6) : « [précision –] titre de la page – nom du site ». Les routes déclarent une
 * clé de traduction (title: 'titre.annonces') ; le titre suit la langue sans nouvelle navigation.
 */
@Injectable({ providedIn: 'root' })
export class TitreTraduit extends TitleStrategy {
  private readonly titre = inject(Title);
  private readonly langue = inject(Langue);
  private readonly cle = signal<CleTexte | null>(null);
  private readonly precision = signal<string | null>(null);

  constructor() {
    super();
    effect(() => {
      const cle = this.cle();
      const morceaux = [this.precision(), cle === null ? null : this.langue.t(cle), this.langue.t('app.nom')];
      this.titre.setTitle(morceaux.filter((morceau) => morceau !== null).join(' – '));
    });
  }

  override updateTitle(etat: RouterStateSnapshot): void {
    this.precision.set(null);
    this.cle.set((this.buildTitle(etat) as CleTexte | undefined) ?? null);
  }

  /** Ajoute en tête un texte propre au contenu affiché (titre d'une annonce). */
  preciser(texte: string): void {
    this.precision.set(texte);
  }
}
