import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Title } from '@angular/platform-browser';
import { Router, TitleStrategy, provideRouter } from '@angular/router';

import { Langue } from '../i18n/langue';
import { TitreTraduit } from './titre-traduit';

@Component({ template: '' })
class Vide {}

describe('TitreTraduit', () => {
  afterEach(() => localStorage.clear());

  beforeEach(() => {
    localStorage.setItem('epouvante.langue', 'fr');
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'annonces', component: Vide, title: 'titre.annonces' },
          { path: 'sans-titre', component: Vide },
        ]),
        { provide: TitleStrategy, useExisting: TitreTraduit },
      ],
    });
  });

  it('donne à chaque page un titre unique, traduit, suivi du nom du site (RGAA 8.6)', async () => {
    await TestBed.inject(Router).navigateByUrl('/annonces');
    TestBed.tick();
    expect(TestBed.inject(Title).getTitle()).toBe("Annonces de troc – La Petite Maison de l'Épouvante");
  });

  it('suit le changement de langue sans navigation', async () => {
    await TestBed.inject(Router).navigateByUrl('/annonces');
    TestBed.inject(Langue).choisir('en');
    TestBed.tick();
    expect(TestBed.inject(Title).getTitle()).toBe('Swap listings – The Little House of Horror');
  });

  it('accepte une précision venant de la page (titre de l’annonce affichée)', async () => {
    await TestBed.inject(Router).navigateByUrl('/annonces');
    TestBed.inject(TitreTraduit).preciser('Figurine Orc');
    TestBed.tick();
    expect(TestBed.inject(Title).getTitle()).toBe("Figurine Orc – Annonces de troc – La Petite Maison de l'Épouvante");
  });

  it('oublie la précision à la navigation suivante', async () => {
    const titre = TestBed.inject(TitreTraduit);
    await TestBed.inject(Router).navigateByUrl('/annonces');
    titre.preciser('Figurine Orc');
    await TestBed.inject(Router).navigateByUrl('/sans-titre');
    TestBed.tick();
    expect(TestBed.inject(Title).getTitle()).toBe("La Petite Maison de l'Épouvante");
  });
});
