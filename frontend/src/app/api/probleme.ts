import { HttpErrorResponse } from '@angular/common/http';

/** Erreur d'API lue de façon défensive : la réponse peut venir d'un proxy et ne pas être un Problem Details. */
export interface Probleme {
  readonly statut: number;
  /** Champ « title » du Problem Details (RFC 9457), stable : sert à distinguer les cas d'un même statut. */
  readonly titre: string | null;
  /** Champs en erreur : clés de l'objet de validation, ou liste des champs contenant des coordonnées. */
  readonly champs: readonly string[];
  /** Statut actuel d'une annonce déjà traitée (409). */
  readonly statutAnnonce: string | null;
}

export function lireProbleme(erreur: HttpErrorResponse): Probleme {
  const corps: unknown = erreur.error;
  const objet = typeof corps === 'object' && corps !== null && !(corps instanceof ProgressEvent) ? (corps as Record<string, unknown>) : {};
  return {
    statut: erreur.status,
    titre: texte(objet['title']),
    champs: lireChamps(objet['champs']),
    statutAnnonce: texte(objet['statut']),
  };
}

function lireChamps(champs: unknown): string[] {
  if (Array.isArray(champs)) {
    return champs.filter((champ): champ is string => typeof champ === 'string');
  }
  return typeof champs === 'object' && champs !== null ? Object.keys(champs) : [];
}

function texte(valeur: unknown): string | null {
  return typeof valeur === 'string' ? valeur : null;
}
