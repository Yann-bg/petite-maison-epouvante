import { DOCUMENT } from '@angular/common';
import { Injectable, effect, inject, signal } from '@angular/core';

import { CleTexte, CodeLangue, TRADUCTIONS } from './traductions';

const CLE_MEMOIRE = 'epouvante.langue';

/**
 * Langue de l'interface (ENF-07). Le changement est immédiat, sans rechargement : l'adresse de la page ne
 * change pas, donc les adresses de retour exactes déclarées dans Keycloak restent valables.
 * L'attribut {@code lang} de la page suit la langue (RGAA, critère 8.3) : les lecteurs d'écran prononcent
 * le texte avec la bonne voix.
 */
@Injectable({ providedIn: 'root' })
export class Langue {
  private readonly document = inject(DOCUMENT);
  private readonly langue = signal<CodeLangue>(this.initiale());

  readonly courante = this.langue.asReadonly();

  constructor() {
    effect(() => {
      this.document.documentElement.lang = this.langue();
    });
  }

  choisir(langue: CodeLangue): void {
    this.langue.set(langue);
    try {
      localStorage.setItem(CLE_MEMOIRE, langue);
    } catch {
      // Stockage bloqué (navigation privée stricte) : le choix vaut pour cette page seulement
    }
  }

  /** Texte dans la langue courante. Lit un signal : un gabarit qui l'appelle se met à jour au changement. */
  t(cle: CleTexte, parametres: Record<string, string | number> = {}): string {
    return TRADUCTIONS[this.langue()][cle].replace(/\{(\w+)\}/g, (_, nom: string) => String(parametres[nom] ?? `{${nom}}`));
  }

  date(iso: string): string {
    return new Intl.DateTimeFormat(this.langue(), { dateStyle: 'long' }).format(new Date(iso));
  }

  private initiale(): CodeLangue {
    let memorisee: string | null = null;
    try {
      memorisee = localStorage.getItem(CLE_MEMOIRE);
    } catch {
      // Stockage indisponible : langue du navigateur
    }
    if (memorisee === 'fr' || memorisee === 'en') {
      return memorisee;
    }
    return navigator.language?.toLowerCase().startsWith('en') ? 'en' : 'fr';
  }
}
