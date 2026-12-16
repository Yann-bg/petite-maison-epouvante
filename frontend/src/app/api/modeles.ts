/**
 * Modèles des API, alignés sur les DTO des services (services/troc/README.md, services/notification/README.md).
 * Les listes fermées reprennent exactement les énumérations Java : une valeur inconnue serait refusée (400).
 */
export const CATEGORIES = ['FIGURINES', 'FILMS', 'BD_COMICS', 'JEUX_DE_SOCIETE', 'FANZINE', 'AFFICHES', 'GOODIES', 'LIVRES'] as const;
export type Categorie = (typeof CATEGORIES)[number];

export const TYPES = ['ECHANGE', 'DON'] as const;
export type TypeAnnonce = (typeof TYPES)[number];

export const ETATS = ['NEUF', 'TRES_BON', 'BON', 'USAGE'] as const;
export type EtatObjet = (typeof ETATS)[number];

export type StatutAnnonce = 'PUBLIEE' | 'A_VERIFIER' | 'REFUSEE';

export interface Pagination {
  readonly page: number;
  readonly taille: number;
}

interface Page<T> {
  readonly contenu: readonly T[];
  readonly page: number;
  readonly taille: number;
  readonly total: number;
  readonly pages: number;
}

interface ContenuAnnonce {
  readonly id: string;
  readonly titre: string;
  readonly description: string;
  readonly type: TypeAnnonce;
  readonly categorie: Categorie;
  readonly etat: EtatObjet;
  readonly contrepartie: string | null;
}

export interface AnnoncePublique extends ContenuAnnonce {
  readonly publieeLe: string;
}

export type PageAnnonces = Page<AnnoncePublique>;

export interface NouvelleAnnonce {
  readonly titre: string;
  readonly description: string;
  readonly type: TypeAnnonce;
  readonly categorie: Categorie;
  readonly etat: EtatObjet;
  readonly contrepartie?: string | null;
}

export interface AnnonceCreee {
  readonly id: string;
  readonly statut: StatutAnnonce;
}

export interface AnnonceAModerer extends ContenuAnnonce {
  readonly creeLe: string;
}

export type FileModeration = Page<AnnonceAModerer>;

export type AnnonceModeree = AnnonceCreee;

export interface Notification {
  readonly id: string;
  readonly idAnnonce: string;
  readonly titre: string;
  readonly categorie: Categorie;
  readonly creeeLe: string;
  readonly lue: boolean;
}

export interface PageNotifications extends Page<Notification> {
  /** Toutes pages confondues : sert à la pastille de navigation. */
  readonly nonLues: number;
}

export interface CentresInteret {
  readonly categories: readonly Categorie[];
}
