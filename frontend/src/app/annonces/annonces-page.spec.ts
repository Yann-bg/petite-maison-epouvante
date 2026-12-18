import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { violationsAccessibilite } from '../testing/accessibilite';
import { annonce, pageAnnonces } from '../testing/donnees';
import { AnnoncesPage } from './annonces-page';

describe('AnnoncesPage (catalogue public)', () => {
  let serveur: HttpTestingController;

  beforeEach(() => {
    localStorage.setItem('epouvante.langue', 'fr');
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'annonces', component: AnnoncesPage }], withComponentInputBinding()),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    serveur = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    serveur.verify();
    localStorage.clear();
  });

  async function ouvrir(url: string) {
    const harnais = await RouterTestingHarness.create(url);
    return { harnais, page: harnais.routeNativeElement as HTMLElement };
  }

  const requete = () => serveur.expectOne((r) => r.url === '/api/troc/annonces');

  it('demande la page et la catégorie de l’adresse (pages numérotées à partir de 1 pour l’humain)', async () => {
    await ouvrir('/annonces?categorie=FILMS&page=2');
    expect(requete().request.params.toString()).toBe('page=1&taille=12&categorie=FILMS');
  });

  it('ignore une catégorie ou une page invalide dans l’adresse au lieu de provoquer une erreur 400', async () => {
    await ouvrir('/annonces?categorie=INCONNUE&page=-3');
    expect(requete().request.params.toString()).toBe('page=0&taille=12');
  });

  it('affiche chaque annonce en étiquette avec un titre de niveau 2 lien vers le détail', async () => {
    const { harnais, page } = await ouvrir('/annonces');
    requete().flush(pageAnnonces([annonce(), annonce({ id: 'a2', titre: 'Affiche', type: 'DON', categorie: 'AFFICHES', contrepartie: null })]));
    await harnais.fixture.whenStable();

    const titres = Array.from(page.querySelectorAll('li article h2 a'));
    expect(titres.map((a) => a.textContent?.trim())).toEqual(['Figurine Orc édition festival', 'Affiche']);
    expect(titres[0].getAttribute('href')).toBe('/annonces/0b9c5f3e-1d2a-4c8b-9e7f-112233445566');
    const premiere = page.querySelector('li article')?.textContent ?? '';
    expect(premiere).toContain('Figurines');
    expect(premiere).toContain('Échange');
    expect(premiere).toContain('16 décembre 2026');
    expect(premiere).toContain('Recherche en échange : Affiche originale');
    expect(page.textContent).toContain('2 annonces');
  });

  it('filtre par catégorie avec un bouton (pas de changement de contexte à la sélection, RGAA 7.5)', async () => {
    const { harnais, page } = await ouvrir('/annonces?page=3');
    requete().flush(pageAnnonces([], 2, 3));
    await harnais.fixture.whenStable();

    const liste = page.querySelector<HTMLSelectElement>('select#categorie');
    expect(page.querySelector('label[for="categorie"]')?.textContent?.trim()).toBe('Catégorie');
    liste!.value = 'LIVRES';
    liste!.dispatchEvent(new Event('change'));
    expect(TestBed.inject(Router).url).toBe('/annonces?page=3');

    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/annonces?categorie=LIVRES'));
    await vi.waitFor(() => requete().flush(pageAnnonces([])));
    await harnais.fixture.whenStable();
  });

  it('propose la pagination par liens, avec la position courante', async () => {
    const { harnais, page } = await ouvrir('/annonces?categorie=FILMS&page=2');
    requete().flush(pageAnnonces([annonce()], 1, 3));
    await harnais.fixture.whenStable();

    const navigation = page.querySelector('nav[aria-label="Pagination"]');
    expect(navigation?.textContent).toContain('Page 2 sur 3');
    const liens = Array.from(navigation?.querySelectorAll('a') ?? []).map((a) => [a.textContent?.trim(), a.getAttribute('href')]);
    expect(liens).toEqual([
      ['Page précédente', '/annonces?categorie=FILMS&page=1'],
      ['Page suivante', '/annonces?categorie=FILMS&page=3'],
    ]);
  });

  it('n’affiche pas de pagination pour une seule page', async () => {
    const { harnais, page } = await ouvrir('/annonces');
    requete().flush(pageAnnonces([annonce()]));
    await harnais.fixture.whenStable();
    expect(page.querySelector('nav[aria-label="Pagination"]')).toBeNull();
  });

  it('invite à proposer quand le catalogue est vide', async () => {
    const { harnais, page } = await ouvrir('/annonces');
    requete().flush(pageAnnonces([]));
    await harnais.fixture.whenStable();
    expect(page.textContent).toContain('Aucune annonce pour le moment.');
  });

  it('signale une panne et permet de réessayer', async () => {
    const { harnais, page } = await ouvrir('/annonces');
    requete().flush(null, { status: 503, statusText: 'Service Unavailable' });
    await harnais.fixture.whenStable();

    expect(page.querySelector('[role="alert"]')?.textContent).toContain('Le service ne répond pas');
    page.querySelector<HTMLButtonElement>('[role="alert"] button')!.click();
    await vi.waitFor(() => requete().flush(pageAnnonces([annonce()])));
    await harnais.fixture.whenStable();
    expect(page.querySelectorAll('li article')).toHaveLength(1);
  });

  it('ne présente aucune violation axe-core', async () => {
    const { harnais, page } = await ouvrir('/annonces?page=2');
    requete().flush(pageAnnonces([annonce(), annonce({ id: 'a2', type: 'DON', contrepartie: null })], 1, 3));
    await harnais.fixture.whenStable();
    expect(await violationsAccessibilite(page)).toEqual([]);
  });
});
