import { violationsAccessibilite } from './accessibilite';

/** Témoin : sans lui, un audit qui ne détecte plus rien passerait tous les tests « aucune violation ». */
describe('violationsAccessibilite', () => {
  it('détecte une image sans alternative, un champ sans étiquette et un bouton sans nom', async () => {
    const page = document.createElement('main');
    page.innerHTML = '<h1>Témoin</h1><img src="x.png"><input type="text"><button type="button"></button>';
    document.body.append(page);

    const violations = await violationsAccessibilite(page);
    page.remove();

    expect(violations.map((v) => v.split(' : ')[0])).toEqual(expect.arrayContaining(['image-alt', 'label', 'button-name']));
  });
});
