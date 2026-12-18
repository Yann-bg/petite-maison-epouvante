import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { FileModeration } from '../api/modeles';
import { Annonceur } from '../shell/annonceur';
import { violationsAccessibilite } from '../testing/accessibilite';
import { aModerer, page as unePage } from '../testing/donnees';
import { ModerationPage } from './moderation-page';

describe('ModerationPage (US-04)', () => {
  let serveur: HttpTestingController;
  let page: HTMLElement;
  let stable: () => Promise<unknown>;
  const file: FileModeration = unePage([
    aModerer({ id: 'a1', titre: 'Masque', description: 'Masque en latex, taille unique.' }),
    aModerer({ id: 'a2', titre: 'Fanzine' }),
  ]);
  const lireFile = () => serveur.expectOne((r) => r.url === '/api/troc/moderation/annonces');

  beforeEach(async () => {
    localStorage.setItem('epouvante.langue', 'fr');
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'moderation', component: ModerationPage }], withComponentInputBinding()),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    serveur = TestBed.inject(HttpTestingController);
    const harnais = await RouterTestingHarness.create('/moderation');
    page = harnais.routeNativeElement as HTMLElement;
    stable = () => harnais.fixture.whenStable();
    const requete = lireFile();
    expect(requete.request.params.toString()).toBe('page=0&taille=10');
    requete.flush(file);
    await stable();
  });

  afterEach(() => {
    serveur.verify();
    localStorage.clear();
  });

  const article = (n: number) => page.querySelectorAll('li article')[n];
  const bouton = (n: number, debut: string) =>
    Array.from(article(n).querySelectorAll('button')).find((b) => b.textContent?.trim().startsWith(debut))!;

  async function recharger(contenu = file): Promise<void> {
    await vi.waitFor(() => lireFile().flush(contenu));
    await stable();
  }

  it('montre tout le contenu à juger, sans auteur, avec des actions nommées par annonce (RGAA 6.1)', () => {
    expect(page.querySelectorAll('li article')).toHaveLength(2);
    expect(article(0).textContent).toContain('Masque en latex, taille unique.');
    expect(article(0).textContent).toContain('Proposée le 15 décembre 2026');
    expect(article(0).querySelector('h2 a')).toBeNull();
    expect(Array.from(article(0).querySelectorAll('button'), (b) => b.textContent?.trim())).toEqual([
      'Valider « Masque »',
      'Refuser « Masque »',
    ]);
  });

  it('valide une annonce, l’annonce aux lecteurs d’écran et recharge la file', async () => {
    bouton(0, 'Valider').click();
    const requete = serveur.expectOne('/api/troc/moderation/annonces/a1/validation');
    expect(requete.request.method).toBe('POST');
    requete.flush({ id: 'a1', statut: 'PUBLIEE' });
    await recharger(unePage([aModerer({ id: 'a2', titre: 'Fanzine' })]));

    expect(TestBed.inject(Annonceur).message()).toBe('Annonce « Masque » validée et publiée.');
    expect(page.querySelector('.succes')?.textContent).toContain('Annonce « Masque » validée et publiée.');
    expect(page.querySelectorAll('li article')).toHaveLength(1);
  });

  it('exige un motif de refus avant tout envoi', async () => {
    bouton(0, 'Refuser').click();
    await stable();
    const motif = article(0).querySelector<HTMLTextAreaElement>('textarea')!;
    expect(article(0).querySelector(`label[for="${motif.id}"]`)?.textContent?.trim()).toBe('Motif du refus');
    await new Promise((resolve) => setTimeout(resolve));
    expect(document.activeElement).toBe(motif);

    motif.value = '   ';
    motif.dispatchEvent(new Event('input'));
    bouton(0, 'Confirmer').click();
    await stable();
    expect(motif.getAttribute('aria-invalid')).toBe('true');
    expect(article(0).textContent).toContain('Ce champ est obligatoire.');
  });

  it('refuse une annonce avec un motif', async () => {
    bouton(0, 'Refuser').click();
    await stable();
    const motif = article(0).querySelector<HTMLTextAreaElement>('textarea')!;
    motif.value = 'objet interdit';
    motif.dispatchEvent(new Event('input'));
    bouton(0, 'Confirmer').click();

    const requete = serveur.expectOne('/api/troc/moderation/annonces/a1/refus');
    expect(requete.request.body).toEqual({ motif: 'objet interdit' });
    requete.flush({ id: 'a1', statut: 'REFUSEE' });
    await recharger();
    expect(page.querySelector('.succes')?.textContent).toContain('Annonce « Masque » refusée.');
  });

  it('refuse un motif de plus de 500 caractères comme le service', async () => {
    bouton(0, 'Refuser').click();
    await stable();
    const motif = article(0).querySelector<HTMLTextAreaElement>('textarea')!;
    motif.value = 'x'.repeat(501);
    motif.dispatchEvent(new Event('input'));
    bouton(0, 'Confirmer').click();
    await stable();
    expect(article(0).textContent).toContain('500 caractères au plus.');
  });

  it('annule un refus et rend le focus au bouton Refuser', async () => {
    bouton(0, 'Refuser').click();
    await stable();
    bouton(0, 'Annuler').click();
    await stable();
    expect(article(0).querySelector('textarea')).toBeNull();
    await new Promise((resolve) => setTimeout(resolve));
    expect(document.activeElement).toBe(bouton(0, 'Refuser'));
  });

  it('explique qu’un autre modérateur a déjà traité l’annonce (409) et recharge la file', async () => {
    bouton(0, 'Valider').click();
    serveur
      .expectOne('/api/troc/moderation/annonces/a1/validation')
      .flush({ title: 'annonce déjà traitée', statut: 'REFUSEE' }, { status: 409, statusText: 'Conflict' });
    await recharger();
    expect(page.querySelector('[role="alert"]')?.textContent).toContain('déjà été traitée par un autre modérateur');
  });

  it('explique l’interdiction de modérer sa propre annonce (403)', async () => {
    bouton(1, 'Valider').click();
    serveur
      .expectOne('/api/troc/moderation/annonces/a2/validation')
      .flush({ title: 'auto-modération interdite' }, { status: 403, statusText: 'Forbidden' });
    await stable();
    expect(page.querySelector('[role="alert"]')?.textContent).toContain('Vous ne pouvez pas modérer votre propre annonce.');
  });

  it('ne présente aucune violation axe-core, formulaire de refus ouvert', async () => {
    bouton(0, 'Refuser').click();
    await stable();
    expect(await violationsAccessibilite(page)).toEqual([]);
  });
});

describe('ModerationPage, file vide', () => {
  it('indique qu’il n’y a rien à vérifier', async () => {
    localStorage.setItem('epouvante.langue', 'fr');
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'moderation', component: ModerationPage }], withComponentInputBinding()),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    const harnais = await RouterTestingHarness.create('/moderation');
    TestBed.inject(HttpTestingController).expectOne((r) => r.url === '/api/troc/moderation/annonces').flush(unePage([]));
    await harnais.fixture.whenStable();
    expect(harnais.routeNativeElement?.textContent).toContain('Aucune annonce à vérifier.');
    localStorage.clear();
  });
});
