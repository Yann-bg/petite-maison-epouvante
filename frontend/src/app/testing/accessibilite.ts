import axe from 'axe-core';

/**
 * Audit axe-core d'un rendu de composant (règles WCAG 2.1 A et AA, socle du RGAA 4.1).
 * Le contraste est désactivé ici car jsdom ne calcule pas les styles : il est prouvé par theme.spec.ts.
 */
export async function violationsAccessibilite(element: Element): Promise<string[]> {
  const resultat = await axe.run(element, {
    runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'best-practice'] },
    rules: { 'color-contrast': { enabled: false }, region: { enabled: false } },
  });
  return resultat.violations.map((v) => `${v.id} : ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`);
}
