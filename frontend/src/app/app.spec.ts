import { Component, signal } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';

import { App } from './app';
import { Session } from './auth/session';
import { Langue } from './i18n/langue';
import { violationsAccessibilite } from './testing/accessibilite';

@Component({ template: '<h1 tabindex="-1">Page</h1>' })
class Page {}

describe('App (shell)', () => {
  const connecte = signal(false);
  const moderateur = signal(false);
  const session = { connecte, estModerateur: moderateur, pseudonyme: signal<string | null>(null), connecter: vi.fn(), deconnecter: vi.fn() };

  beforeEach(() => {
    localStorage.setItem('epouvante.langue', 'fr');
    connecte.set(false);
    moderateur.set(false);
    session.pseudonyme.set(null);
    TestBed.configureTestingModule({
      imports: [App],
      providers: [
        provideRouter([
          { path: '', component: Page },
          { path: 'autre', component: Page },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Session, useValue: session },
      ],
    });
  });

  afterEach(() => localStorage.clear());

  async function rendre() {
    const fixture = TestBed.createComponent(App);
    await TestBed.inject(Router).navigateByUrl('/');
    await fixture.whenStable();
    stable = () => fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  let stable: () => Promise<unknown>;

  it('commence par un lien d’évitement vers le contenu principal (RGAA 12.7)', async () => {
    const page = await rendre();
    const premier = page.querySelector('a, button');
    expect(premier?.getAttribute('href')).toBe('#contenu');
    expect(page.querySelector('main#contenu')?.getAttribute('tabindex')).toBe('-1');
  });

  it('montre au visiteur le catalogue et la connexion, rien de réservé aux membres', async () => {
    const page = await rendre();
    const liens = Array.from(page.querySelectorAll('nav a')).map((a) => a.textContent?.trim());
    expect(liens).toEqual(['Annonces']);
    page.querySelector<HTMLButtonElement>('header button.connexion')?.click();
    expect(session.connecter).toHaveBeenCalled();
  });

  it('montre les pages membres et la pastille des non lues une fois connecté', async () => {
    connecte.set(true);
    session.pseudonyme.set('renfield');
    const page = await rendre();
    TestBed.inject(HttpTestingController)
      .expectOne((r) => r.url === '/api/notifications')
      .flush({ contenu: [], page: 0, taille: 1, total: 3, pages: 3, nonLues: 3 });
    await stable();

    const liens = Array.from(page.querySelectorAll('nav a')).map((a) => a.textContent?.replace(/\s+/g, ' ').trim());
    expect(liens).toEqual(['Annonces', 'Proposer un goodie', "Centres d'intérêt", 'Notifications 3, 3 non lues']);
    // Ce qu'entend un lecteur d'écran : la pastille visuelle est masquée, le texte caché la remplace
    const lien = page.querySelector('nav a[href="/notifications"]');
    const lu = Array.from(lien?.childNodes ?? [])
      .filter((n) => n.nodeType === Node.TEXT_NODE || (n instanceof HTMLElement && n.getAttribute('aria-hidden') !== 'true'))
      .map((n) => n.textContent)
      .join('')
      .replace(/\s+/g, ' ')
      .trim();
    expect(lu).toBe('Notifications , 3 non lues');
    expect(page.textContent).toContain('Connecté : renfield');
  });

  it('montre la modération au seul modérateur', async () => {
    connecte.set(true);
    moderateur.set(true);
    const page = await rendre();
    TestBed.inject(HttpTestingController).expectOne((r) => r.url === '/api/notifications');
    expect(page.querySelector('nav a[href="/moderation"]')?.textContent).toContain('Modération');
  });

  it('change de langue sur place, et le bouton annonce sa propre langue (RGAA 8.7)', async () => {
    const page = await rendre();
    const bouton = page.querySelector<HTMLButtonElement>('button[lang="en"]');
    expect(bouton?.textContent?.trim()).toBe('English');
    bouton?.click();
    await stable();
    expect(TestBed.inject(Langue).courante()).toBe('en');
    expect(page.querySelector('nav a')?.textContent?.trim()).toBe('Listings');
    expect(page.querySelector<HTMLButtonElement>('button[lang="fr"]')?.textContent?.trim()).toBe('Français');
  });

  it('place le focus sur le titre de la nouvelle page après une navigation (RGAA 12.8)', async () => {
    const page = await rendre();
    expect(document.activeElement?.tagName).not.toBe('H1');
    await TestBed.inject(Router).navigateByUrl('/autre');
    await new Promise((resolve) => setTimeout(resolve));
    expect(document.activeElement).toBe(page.querySelector('main h1'));
  });

  it('expose une zone de statut unique pour les lecteurs d’écran', async () => {
    const page = await rendre();
    expect(page.querySelectorAll('[aria-live="polite"]')).toHaveLength(1);
  });

  it('ne présente aucune violation axe-core', async () => {
    connecte.set(true);
    moderateur.set(true);
    const page = await rendre();
    TestBed.inject(HttpTestingController).expectOne((r) => r.url === '/api/notifications');
    expect(await violationsAccessibilite(page)).toEqual([]);
  });
});
