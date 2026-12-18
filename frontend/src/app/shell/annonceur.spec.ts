import { TestBed } from '@angular/core/testing';

import { Annonceur } from './annonceur';

describe('Annonceur', () => {
  it('publie un message pour la zone aria-live, puis le même message une seconde fois', async () => {
    const annonceur = TestBed.inject(Annonceur);
    annonceur.annoncer('Annonce validée.');
    expect(annonceur.message()).toBe('Annonce validée.');

    annonceur.annoncer('Annonce validée.');
    expect(annonceur.message()).toBe('');
    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(annonceur.message()).toBe('Annonce validée.');
  });
});
