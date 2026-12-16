import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { violationsAccessibilite } from '../testing/accessibilite';
import { AccesRefusePage, IntrouvablePage } from './pages-simples';

describe('pages d’information', () => {
  beforeEach(() => {
    localStorage.setItem('epouvante.langue', 'fr');
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
  });

  afterEach(() => localStorage.clear());

  it.each<[Type<unknown>, string, string]>([
    [IntrouvablePage, 'Page introuvable', "La page demandée n'existe pas."],
    [AccesRefusePage, 'Accès refusé', 'Cette page est réservée aux modérateurs.'],
  ])('%o explique la situation et ramène à l’accueil', async (composant, titre, texte) => {
    const fixture = TestBed.createComponent(composant);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('h1')?.textContent?.trim()).toBe(titre);
    expect(page.textContent).toContain(texte);
    expect(page.querySelector('a[href="/"]')?.textContent?.trim()).toBe("Retour à l'accueil");
    expect(await violationsAccessibilite(page)).toEqual([]);
  });
});
