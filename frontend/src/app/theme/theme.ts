/**
 * Couleurs du thème : source unique. main.ts les pose en variables CSS (--papier, --encre-douce…) avant le
 * démarrage, et theme.spec.ts vérifie le contraste de chaque paire réellement utilisée par les feuilles de style.
 * Ajouter une paire dans le CSS impose de l'ajouter ici.
 */
export const COULEURS = {
  /** Fond de page : papier gris-vert froid d'une fiche d'inventaire. */
  papier: '#E4E9E2',
  /** Fond des étiquettes d'annonce et des champs. */
  carte: '#F8FAF6',
  encre: '#191D23',
  encreDouce: '#474F59',
  /** Accent : sang séché. Liens, bouton principal, erreurs. */
  sang: '#8A1B2C',
  /** Secondaire : verre de pharmacie. Confirmations, statut « lue ». */
  pharmacie: '#1C5853',
  /** Texte sur fond sang ou pharmacie. */
  blanc: '#FFFFFF',
  /** Anneau de focus : visible sur le papier, la carte et le bouton sang. */
  focus: '#C2560F',
} as const;

export type Couleur = keyof typeof COULEURS;

/** [texte, fond] : RGAA 3.2, 4,5:1 pour du texte de taille courante. */
export const PAIRES_TEXTE: readonly (readonly [Couleur, Couleur])[] = [
  ['encre', 'papier'],
  ['encre', 'carte'],
  ['encreDouce', 'papier'],
  ['encreDouce', 'carte'],
  ['sang', 'papier'],
  ['sang', 'carte'],
  ['pharmacie', 'papier'],
  ['pharmacie', 'carte'],
  ['blanc', 'sang'],
  ['blanc', 'pharmacie'],
  ['blanc', 'encre'],
];

/** [élément, fond] : RGAA 3.3, 3:1 pour les composants d'interface (bordures de champs, focus). */
export const PAIRES_NON_TEXTE: readonly (readonly [Couleur, Couleur])[] = [
  ['focus', 'papier'],
  ['focus', 'carte'],
  ['focus', 'encre'],
  ['encreDouce', 'carte'],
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
