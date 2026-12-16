import { AnnonceAModerer, AnnoncePublique, PageAnnonces } from '../api/modeles';

export function annonce(surcharge: Partial<AnnoncePublique> = {}): AnnoncePublique {
  return {
    id: '0b9c5f3e-1d2a-4c8b-9e7f-112233445566',
    titre: 'Figurine Orc édition festival',
    description: 'Figurine de 30 cm, boîte d’origine, jamais déballée.',
    type: 'ECHANGE',
    categorie: 'FIGURINES',
    etat: 'NEUF',
    contrepartie: 'Affiche originale',
    publieeLe: '2026-12-16T09:00:00Z',
    ...surcharge,
  };
}

export function aModerer(surcharge: Partial<AnnonceAModerer> = {}): AnnonceAModerer {
  const { publieeLe: _ignore, ...contenu } = annonce();
  return { ...contenu, creeLe: '2026-12-15T08:00:00Z', ...surcharge };
}

export function page<T>(contenu: T[], numero = 0, pages = 1): { contenu: T[]; page: number; taille: number; total: number; pages: number } {
  return { contenu, page: numero, taille: 12, total: contenu.length + numero * 12, pages };
}

export function pageAnnonces(contenu: AnnoncePublique[], numero = 0, pages = 1): PageAnnonces {
  return page(contenu, numero, pages);
}
