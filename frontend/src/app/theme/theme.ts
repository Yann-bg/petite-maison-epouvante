/**
 * Couleurs du thème : source unique. main.ts les pose en variables CSS (--nuit, --ivoire-doux…) avant le
 * démarrage, et theme.spec.ts vérifie le contraste de chaque paire réellement utilisée par les feuilles de style.
 * Ajouter une paire dans le CSS impose de l'ajouter ici.
 *
 * Direction : bibliothèque d'épouvante à la chandelle. Fonds charbon, texte ivoire vieilli, or des reliures
 * pour les liens et les filets, bordeaux pour l'action principale. Le rouge reste un accent.
 */
export const COULEURS = {
  /** Fond de page : noir charbon. */
  nuit: '#141416',
  /** Fond secondaire : bandeau, panneaux de formulaire. */
  anthracite: '#202024',
  /** Surface des fiches d'annonce et des champs. */
  carte: '#29272A',
  /** Texte principal : ivoire vieilli. */
  ivoire: '#E9E0D0',
  /** Texte secondaire, bordures de champs. */
  ivoireDoux: '#B3A99A',
  /** Or vieilli des reliures : liens, filets, cotes, confirmations. */
  or: '#B49A65',
  /** Accent principal : bordeaux profond. Fond du bouton principal. */
  bordeaux: '#791F32',
  /** Accent secondaire : rouge sombre. Survol du bouton principal, pastille des notifications. */
  sang: '#A52A36',
  /** Rouge lisible sur fond sombre : erreurs, mentions « non lue » et « don ». */
  sangClair: '#F08A8F',
  /** Anneau de focus : flamme de bougie, visible sur tous les fonds et sur le bouton bordeaux. */
  flamme: '#F2B544',
} as const;

export type Couleur = keyof typeof COULEURS;

/** [texte, fond] : RGAA 3.2, 4,5:1 pour du texte de taille courante. */
export const PAIRES_TEXTE: readonly (readonly [Couleur, Couleur])[] = [
  ['ivoire', 'nuit'],
  ['ivoire', 'anthracite'],
  ['ivoire', 'carte'],
  ['ivoireDoux', 'nuit'],
  ['ivoireDoux', 'anthracite'],
  ['ivoireDoux', 'carte'],
  ['or', 'nuit'],
  ['or', 'anthracite'],
  ['or', 'carte'],
  ['sangClair', 'nuit'],
  ['sangClair', 'anthracite'],
  ['sangClair', 'carte'],
  ['ivoire', 'bordeaux'],
  ['ivoire', 'sang'],
  ['nuit', 'or'],
  ['nuit', 'flamme'],
];

/** [élément, fond] : RGAA 3.3, 3:1 pour les composants d'interface (bordures de champs, focus). */
export const PAIRES_NON_TEXTE: readonly (readonly [Couleur, Couleur])[] = [
  ['flamme', 'nuit'],
  ['flamme', 'anthracite'],
  ['flamme', 'carte'],
  ['flamme', 'bordeaux'],
  ['ivoireDoux', 'carte'],
  ['ivoireDoux', 'anthracite'],
  ['or', 'carte'],
];

export function contraste(a: string, b: string): number {
  const [clair, sombre] = [luminance(a), luminance(b)].sort((x, y) => y - x);
  return (clair + 0.05) / (sombre + 0.05);
}

export function appliquerTheme(racine: HTMLElement): void {
  for (const [nom, valeur] of Object.entries(COULEURS)) {
    racine.style.setProperty(`--${nom.replace(/[A-Z]/g, (m) => `-${m.toLowerCase()}`)}`, valeur);
  }
}

function luminance(hex: string): number {
  const [r, g, b] = [1, 3, 5].map((i) => {
    const c = Number.parseInt(hex.slice(i, i + 2), 16) / 255;
    return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}
