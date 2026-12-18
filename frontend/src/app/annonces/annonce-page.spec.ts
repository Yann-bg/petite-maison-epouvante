import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Title } from '@angular/platform-browser';
import { TitleStrategy, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { TitreTraduit } from '../shell/titre-traduit';
import { violationsAccessibilite } from '../testing/accessibilite';
import { annonce } from '../testing/donnees';
import { AnnoncePage } from './annonce-page';

describe('AnnoncePage (détail public)', () => {
  let serveur: HttpTestingController;
  const ID = '0b9c5f3e-1d2a-4c8b-9e7f-112233445566';

  beforeEach(() => {
    localStorage.setItem('epouvante.langue', 'fr');
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'annonces/:id', component: AnnoncePage, title: 'titre.annonce' }], withComponentInputBinding()),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: TitleStrategy, useExisting: TitreTraduit },
      ],
    });
    serveur = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    serveur.verify();
    localStorage.clear();
  });

  async function ouvrir(reponse: (r: ReturnType<HttpTestingController['expectOne']>) => void) {
    const harnais = await RouterTestingHarness.create(`/annonces/${ID}`);
    reponse(serveur.expectOne(`/api/troc/annonces/${ID}`));
    await harnais.fixture.whenStable();
    return harnais.routeNativeElement as HTMLElement;
  }

  it('affiche tout le contenu de l’annonce, le titre en h1 et dans l’onglet', async () => {
    const page = await ouvrir((r) => r.flush(annonce({ description: 'Ligne 1\nLigne 2' })));

    expect(page.querySelector('h1')?.textContent?.trim()).toBe('Figurine Orc édition festival');
    expect(TestBed.inject(Title).getTitle()).toBe("Figurine Orc édition festival – Annonce – La Petite Maison de l'Épouvante");
    const caracteristiques = Array.from(page.querySelectorAll('dl > div')).map((d) =>
      Array.from(d.children, (e) => e.textContent?.trim()).join(' '),
    );
    expect(caracteristiques).toEqual(['Catégorie Figurines', 'Type Échange', 'État Neuf']);
    expect(page.textContent).toContain('Ligne 1\nLigne 2');
    expect(page.querySelector('a[href="/annonces"]')?.textContent?.trim()).toBe('Retour aux annonces');
  });

  it('distingue une annonce introuvable (404) d’une panne', async () => {
    const page = await ouvrir((r) => r.flush(null, { status: 404, statusText: 'Not Found' }));
    expect(page.querySelector('h1')?.textContent?.trim()).toBe('Annonce');
    expect(page.textContent).toContain("Cette annonce n'existe pas ou n'est plus publiée.");
    expect(page.querySelector('[role="alert"]')).toBeNull();
  });

  it('propose de réessayer en cas de panne', async () => {
    const page = await ouvrir((r) => r.flush(null, { status: 502, statusText: 'Bad Gateway' }));
    expect(page.querySelector('[role="alert"] button')).not.toBeNull();
  });

  it('ne présente aucune violation axe-core', async () => {
    const page = await ouvrir((r) => r.flush(annonce()));
    expect(await violationsAccessibilite(page)).toEqual([]);
  });
});
