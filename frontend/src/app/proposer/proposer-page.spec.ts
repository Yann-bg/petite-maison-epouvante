import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { Session } from '../auth/session';
import { violationsAccessibilite } from '../testing/accessibilite';
import { ProposerPage } from './proposer-page';

describe('ProposerPage (US-02)', () => {
  let serveur: HttpTestingController;
  let page: HTMLElement;
  let stable: () => Promise<unknown>;
  const session = { connecte: signal(true), connecter: vi.fn() };

  beforeEach(async () => {
    localStorage.setItem('epouvante.langue', 'fr');
    session.connecter.mockClear();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'proposer', component: ProposerPage }]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Session, useValue: session },
      ],
    });
    serveur = TestBed.inject(HttpTestingController);
    const harnais = await RouterTestingHarness.create('/proposer');
    page = harnais.routeNativeElement as HTMLElement;
    stable = () => harnais.fixture.whenStable();
  });

  afterEach(() => {
    serveur.verify();
    localStorage.clear();
  });

  function saisir(selecteur: string, valeur: string): void {
    const champ = page.querySelector<HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement>(selecteur)!;
    champ.value = valeur;
    champ.dispatchEvent(new Event(champ instanceof HTMLSelectElement ? 'change' : 'input'));
  }

  function cocher(valeur: string): void {
    const radio = page.querySelector<HTMLInputElement>(`#type-${valeur}`)!;
    radio.click();
  }

  async function remplirEtEnvoyer(type: 'DON' | 'ECHANGE' = 'DON'): Promise<void> {
    saisir('#titre', 'Figurine Orc édition festival');
    saisir('#description', 'Figurine de 30 cm, boîte d’origine, jamais déballée.');
    cocher(type);
    saisir('#categorie', 'FIGURINES');
    saisir('#etat', 'NEUF');
    await stable();
    await envoyer();
  }

  async function envoyer(): Promise<void> {
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    await stable();
  }

  it('associe chaque champ à son étiquette et à son aide (RGAA 11.1, 11.2)', () => {
    for (const id of ['titre', 'description', 'categorie', 'etat']) {
      const champ = page.querySelector(`#${id}`)!;
      expect(page.querySelector(`label[for="${id}"]`), id).not.toBeNull();
      expect(champ.getAttribute('aria-required'), id).toBe('true');
    }
    expect(page.querySelector('#titre')?.getAttribute('aria-describedby')).toContain('titre-aide');
    expect(page.querySelector('fieldset legend')?.textContent).toContain('Type de proposition');
    expect(page.querySelector('form')?.hasAttribute('novalidate')).toBe(true);
  });

  it('n’envoie rien et résume les erreurs, avec un lien vers chaque champ (RGAA 11.10)', async () => {
    await envoyer();

    const resume = page.querySelector<HTMLElement>('#resume-erreurs')!;
    expect(resume.textContent).toContain('Le formulaire contient 5 erreur(s)');
    expect(Array.from(resume.querySelectorAll('a')).map((a) => a.getAttribute('href'))).toEqual([
      '#titre',
      '#description',
      '#type-ECHANGE',
      '#categorie',
      '#etat',
    ]);
    await new Promise((resolve) => setTimeout(resolve));
    expect(document.activeElement).toBe(resume);
    const titre = page.querySelector('#titre')!;
    expect(titre.getAttribute('aria-invalid')).toBe('true');
    expect(page.querySelector(`#${titre.getAttribute('aria-describedby')?.split(' ').find((id) => id.endsWith('-erreur'))}`)?.textContent).toContain(
      'Ce champ est obligatoire.',
    );
  });

  it('vérifie les longueurs comme le service (5 à 80, 20 à 2 000)', async () => {
    saisir('#titre', 'Orc');
    saisir('#description', 'trop court');
    await envoyer();
    expect(page.querySelector('#titre-erreur')?.textContent).toContain('Entre 5 et 80 caractères.');
    expect(page.querySelector('#description-erreur')?.textContent).toContain('Entre 20 et 2000 caractères.');
  });

  it('ne propose la contrepartie que pour un échange', async () => {
    cocher('DON');
    await stable();
    expect(page.querySelector('#contrepartie')).toBeNull();
    cocher('ECHANGE');
    await stable();
    expect(page.querySelector('#contrepartie')).not.toBeNull();
  });

  it('publie un don conforme et confirme la publication avec un lien vers l’annonce', async () => {
    await remplirEtEnvoyer();
    const requete = serveur.expectOne('/api/troc/annonces');
    expect(requete.request.body).toEqual({
      titre: 'Figurine Orc édition festival',
      description: 'Figurine de 30 cm, boîte d’origine, jamais déballée.',
      type: 'DON',
      categorie: 'FIGURINES',
      etat: 'NEUF',
    });
    expect(page.querySelector<HTMLButtonElement>('button[type="submit"]')?.disabled).toBe(true);
    requete.flush({ id: 'a1', statut: 'PUBLIEE' }, { status: 201, statusText: 'Created' });
    await stable();

    const confirmation = page.querySelector('.succes');
    expect(confirmation?.textContent).toContain('Votre annonce est publiée.');
    expect(confirmation?.querySelector('a[href="/annonces/a1"]')).not.toBeNull();
    expect(page.querySelector('form')).toBeNull();
  });

  it('explique qu’une annonce retenue par la modération attend un modérateur', async () => {
    await remplirEtEnvoyer('ECHANGE');
    serveur.expectOne('/api/troc/annonces').flush({ id: 'a2', statut: 'A_VERIFIER' }, { status: 201, statusText: 'Created' });
    await stable();
    const confirmation = page.querySelector('.succes');
    expect(confirmation?.textContent).toContain('après vérification par un modérateur');
    expect(confirmation?.querySelector('a[href="/annonces/a2"]')).toBeNull();
  });

  it('signale sur le bon champ les coordonnées refusées par le service', async () => {
    await remplirEtEnvoyer();
    serveur
      .expectOne('/api/troc/annonces')
      .flush({ title: 'coordonnées interdites', status: 400, champs: ['description'] }, { status: 400, statusText: 'Bad Request' });
    await stable();

    expect(page.querySelector('#description')?.getAttribute('aria-invalid')).toBe('true');
    expect(page.querySelector('#description-erreur')?.textContent).toContain('Retirez e-mail, numéro de téléphone et liens');
    expect(page.querySelector('#resume-erreurs')?.textContent).toContain('1 erreur(s)');
    expect(page.querySelector('#titre')?.getAttribute('aria-invalid')).toBe('false');

    saisir('#description', 'Figurine de 30 cm, à échanger sur la plateforme.');
    await stable();
    expect(page.querySelector('#description')?.getAttribute('aria-invalid')).toBe('false');
  });

  it('affiche le champ refusé par la validation du service', async () => {
    await remplirEtEnvoyer();
    serveur
      .expectOne('/api/troc/annonces')
      .flush({ title: 'requête invalide', status: 400, champs: { categorie: 'obligatoire' } }, { status: 400, statusText: 'Bad Request' });
    await stable();
    expect(page.querySelector('#categorie-erreur')?.textContent).toContain('Valeur refusée par le serveur.');
  });

  it('propose de se reconnecter si la session a expiré (401), sans perdre la saisie', async () => {
    await remplirEtEnvoyer();
    serveur.expectOne('/api/troc/annonces').flush(null, { status: 401, statusText: 'Unauthorized' });
    await stable();

    const alerte = page.querySelector('[role="alert"]');
    expect(alerte?.textContent).toContain('Votre session a expiré.');
    expect(page.querySelector<HTMLInputElement>('#titre')?.value).toBe('Figurine Orc édition festival');
    alerte?.querySelector('button')?.click();
    expect(session.connecter).toHaveBeenCalled();
  });

  it('signale une panne du service sans perdre la saisie', async () => {
    await remplirEtEnvoyer();
    serveur.expectOne('/api/troc/annonces').flush(null, { status: 503, statusText: 'Service Unavailable' });
    await stable();
    expect(page.querySelector('[role="alert"]')?.textContent).toContain('Le service ne répond pas');
    expect(page.querySelector<HTMLButtonElement>('button[type="submit"]')?.disabled).toBe(false);
  });

  it('ne présente aucune violation axe-core, y compris avec des erreurs affichées', async () => {
    expect(await violationsAccessibilite(page)).toEqual([]);
    await envoyer();
    expect(await violationsAccessibilite(page)).toEqual([]);
  });
});
