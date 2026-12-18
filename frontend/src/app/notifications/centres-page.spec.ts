import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { Annonceur } from '../shell/annonceur';
import { violationsAccessibilite } from '../testing/accessibilite';
import { CentresPage } from './centres-page';

describe('CentresPage (US-05)', () => {
  let serveur: HttpTestingController;
  let page: HTMLElement;
  let stable: () => Promise<unknown>;

  beforeEach(async () => {
    localStorage.setItem('epouvante.langue', 'fr');
    TestBed.configureTestingModule({
      providers: [provideRouter([{ path: 'centres', component: CentresPage }]), provideHttpClient(), provideHttpClientTesting()],
    });
    serveur = TestBed.inject(HttpTestingController);
    const harnais = await RouterTestingHarness.create('/centres');
    page = harnais.routeNativeElement as HTMLElement;
    stable = () => harnais.fixture.whenStable();
  });

  afterEach(() => {
    serveur.verify();
    localStorage.clear();
  });

  const coches = () => Array.from(page.querySelectorAll<HTMLInputElement>('input[type="checkbox"]:checked')).map((c) => c.value);

  async function charger(categories: string[]): Promise<void> {
    serveur.expectOne('/api/notifications/centres-interet').flush({ categories });
    await stable();
  }

  it('coche les centres d’intérêt enregistrés, dans un groupe légendé (RGAA 11.5, 11.6)', async () => {
    await charger(['FILMS', 'FIGURINES']);
    expect(page.querySelector('fieldset legend')?.textContent?.trim()).toBe('Catégories suivies');
    expect(page.querySelectorAll('input[type="checkbox"]')).toHaveLength(8);
    expect(coches()).toEqual(['FIGURINES', 'FILMS']);
    expect(page.querySelector('label[for="centre-FILMS"]')?.textContent?.trim()).toBe('Films');
  });

  it('enregistre la sélection (« FIGURINES » et « FILMS ») et confirme', async () => {
    await charger([]);
    page.querySelector<HTMLInputElement>('#centre-FILMS')!.click();
    page.querySelector<HTMLInputElement>('#centre-FIGURINES')!.click();
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));

    const ecriture = serveur.expectOne((r) => r.method === 'PUT');
    expect(ecriture.request.body).toEqual({ categories: ['FIGURINES', 'FILMS'] });
    ecriture.flush({ categories: ['FIGURINES', 'FILMS'] });
    await stable();
    expect(page.querySelector('.succes')?.textContent).toContain("Centres d'intérêt enregistrés.");
    expect(TestBed.inject(Annonceur).message()).toBe("Centres d'intérêt enregistrés.");
  });

  it('une liste vide retire tous les centres d’intérêt', async () => {
    await charger(['LIVRES']);
    page.querySelector<HTMLInputElement>('#centre-LIVRES')!.click();
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    expect(serveur.expectOne((r) => r.method === 'PUT').request.body).toEqual({ categories: [] });
  });

  it('signale l’échec de l’enregistrement sans perdre la sélection', async () => {
    await charger([]);
    page.querySelector<HTMLInputElement>('#centre-FANZINE')!.click();
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    serveur.expectOne((r) => r.method === 'PUT').flush(null, { status: 500, statusText: 'Erreur' });
    await stable();
    expect(page.querySelector('[role="alert"]')?.textContent).toContain('Le service ne répond pas');
    expect(coches()).toEqual(['FANZINE']);
  });

  it('ne présente aucune violation axe-core', async () => {
    await charger(['FILMS']);
    expect(await violationsAccessibilite(page)).toEqual([]);
  });
});
