import { TestBed } from '@angular/core/testing';

import { Langue } from './langue';
import { TRADUCTIONS } from './traductions';

describe('Langue', () => {
  function creer(navigateur = 'fr-FR'): Langue {
    vi.spyOn(navigator, 'language', 'get').mockReturnValue(navigateur);
    TestBed.resetTestingModule();
    const langue = TestBed.inject(Langue);
    TestBed.tick();
    return langue;
  }

  beforeEach(() => localStorage.clear());
  afterEach(() => vi.restoreAllMocks());

  it('parle français par défaut', () => {
    const langue = creer('de-DE');

    expect(langue.courante()).toBe('fr');
    expect(langue.t('nav.annonces')).toBe('Annonces');
  });

  it("suit la langue du navigateur quand c'est l'anglais", () => {
    expect(creer('en-GB').courante()).toBe('en');
  });

  it("change de langue, met à jour l'attribut lang de la page et retient le choix", () => {
    const langue = creer();
    // Valeur de départ connue : un test précédent a pu laisser « en » sur la page
    document.documentElement.lang = 'fr';

    langue.choisir('en');
    TestBed.tick();

    expect(langue.t('nav.annonces')).toBe('Listings');
    expect(document.documentElement.lang).toBe('en');
    expect(localStorage.getItem('epouvante.langue')).toBe('en');
    expect(creer('fr-FR').courante()).toBe('en');
  });

  it('ignore une langue mémorisée inconnue', () => {
    localStorage.setItem('epouvante.langue', 'klingon');

    expect(creer('fr-FR').courante()).toBe('fr');
  });

  it('remplace les paramètres du texte', () => {
    const langue = creer();

    expect(langue.t('pagination.position', { page: 2, pages: 5 })).toBe('Page 2 sur 5');
  });

  it('formate les dates dans la langue courante', () => {
    const langue = creer();
    const date = '2026-12-16T09:00:00Z';

    expect(langue.date(date)).toContain('décembre');
    langue.choisir('en');
    expect(langue.date(date)).toContain('December');
  });

  it("les deux langues traduisent exactement les mêmes textes, sans texte vide", () => {
    const fr = Object.keys(TRADUCTIONS.fr).sort();
    const en = Object.keys(TRADUCTIONS.en).sort();

    expect(en).toEqual(fr);
    for (const textes of [TRADUCTIONS.fr, TRADUCTIONS.en]) {
      expect(Object.values(textes).filter((texte) => texte.trim() === '')).toEqual([]);
    }
  });

  it("ne mémorise rien si le stockage du navigateur est indisponible", () => {
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('stockage bloqué');
    });
    const langue = creer();

    expect(() => langue.choisir('en')).not.toThrow();
    expect(langue.courante()).toBe('en');
  });
});
