import { COULEURS, PAIRES_NON_TEXTE, PAIRES_TEXTE, appliquerTheme, contraste } from './theme';

describe('thème', () => {
  it('calcule le contraste selon la formule WCAG 2 (luminance relative)', () => {
    expect(contraste('#000000', '#FFFFFF')).toBeCloseTo(21, 5);
    expect(contraste('#FFFFFF', '#FFFFFF')).toBeCloseTo(1, 5);
    expect(contraste('#767676', '#FFFFFF')).toBeCloseTo(4.54, 2);
  });

  it.each(PAIRES_TEXTE)('texte %s sur %s : contraste ≥ 4,5:1 (RGAA 3.2)', (texte, fond) => {
    expect(contraste(COULEURS[texte], COULEURS[fond])).toBeGreaterThanOrEqual(4.5);
  });

  it.each(PAIRES_NON_TEXTE)('élément graphique %s sur %s : contraste ≥ 3:1 (RGAA 3.3, focus et bordures de champs)', (element, fond) => {
    expect(contraste(COULEURS[element], COULEURS[fond])).toBeGreaterThanOrEqual(3);
  });

  it('expose chaque couleur en variable CSS sur la racine', () => {
    const racine = document.createElement('div');
    appliquerTheme(racine);
    expect(racine.style.getPropertyValue('--papier')).toBe(COULEURS.papier);
    expect(racine.style.getPropertyValue('--encre-douce')).toBe(COULEURS.encreDouce);
  });
});
