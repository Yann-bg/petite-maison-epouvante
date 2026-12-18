import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { Notification, PageNotifications } from '../api/modeles';
import { Session } from '../auth/session';
import { violationsAccessibilite } from '../testing/accessibilite';
import { CompteurNotifications } from './compteur-notifications';
import { NotificationsPage } from './notifications-page';

function notification(id: string, lue: boolean, creeeLe: string): Notification {
  return { id, idAnnonce: `annonce-${id}`, titre: `Goodie ${id}`, categorie: 'FILMS', creeeLe, lue };
}

describe('NotificationsPage (US-07)', () => {
  let serveur: HttpTestingController;
  let page: HTMLElement;
  let stable: () => Promise<unknown>;

  const alice: PageNotifications = {
    contenu: [
      notification('n3', false, '2026-12-16T09:00:00Z'),
      notification('n2', true, '2026-12-15T09:00:00Z'),
      notification('n1', false, '2026-12-14T09:00:00Z'),
    ],
    page: 0,
    taille: 20,
    total: 3,
    pages: 1,
    nonLues: 2,
  };

  beforeEach(async () => {
    localStorage.setItem('epouvante.langue', 'fr');
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'notifications', component: NotificationsPage }], withComponentInputBinding()),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Session, useValue: { connecte: signal(false) } },
      ],
    });
    serveur = TestBed.inject(HttpTestingController);
    const harnais = await RouterTestingHarness.create('/notifications');
    page = harnais.routeNativeElement as HTMLElement;
    stable = () => harnais.fixture.whenStable();
    serveur.expectOne((r) => r.url === '/api/notifications').flush(alice);
    await stable();
  });

  afterEach(() => {
    serveur.verify();
    localStorage.clear();
  });

  it('montre les 3 notifications d’Alice, la plus récente d’abord, dont 2 non lues', () => {
    expect(page.textContent).toContain('3 notifications, dont 2 non lues.');
    const elements = Array.from(page.querySelectorAll('li'));
    expect(elements.map((li) => li.querySelector('a')?.textContent?.trim())).toEqual([
      'Nouvelle annonce : Goodie n3',
      'Nouvelle annonce : Goodie n2',
      'Nouvelle annonce : Goodie n1',
    ]);
    expect(elements[0].querySelector('a')?.getAttribute('href')).toBe('/annonces/annonce-n3');
    // L'état lu ou non lu est écrit, pas seulement signalé par une couleur (RGAA 3.1)
    expect(elements.map((li) => li.querySelector('.statut')?.textContent?.trim())).toEqual(['Non lue', 'Lue', 'Non lue']);
    expect(TestBed.inject(CompteurNotifications).nonLues()).toBe(2);
  });

  it('marque une notification comme lue et met à jour la pastille', async () => {
    const bouton = page.querySelector<HTMLButtonElement>('li:first-child button')!;
    expect(bouton.textContent?.trim()).toBe('Marquer « Goodie n3 » comme lue');
    expect(page.querySelectorAll('li button')).toHaveLength(2);

    bouton.click();
    const requete = serveur.expectOne('/api/notifications/n3/lue');
    expect(requete.request.method).toBe('PUT');
    requete.flush(null, { status: 204, statusText: 'No Content' });
    await stable();

    expect(page.querySelector('li:first-child .statut')?.textContent?.trim()).toBe('Lue');
    expect(page.querySelectorAll('li button')).toHaveLength(1);
    expect(page.textContent).toContain('3 notifications, dont 1 non lues.');
    expect(TestBed.inject(CompteurNotifications).nonLues()).toBe(1);
    // Le bouton a disparu : le focus va sur la notification, pas sur le haut de page
    await new Promise((resolve) => setTimeout(resolve));
    expect(document.activeElement).toBe(page.querySelector('li:first-child article'));
  });

  it('recharge la liste si la notification n’existe plus (404)', async () => {
    page.querySelector<HTMLButtonElement>('li:first-child button')!.click();
    serveur.expectOne('/api/notifications/n3/lue').flush(null, { status: 404, statusText: 'Not Found' });
    await vi.waitFor(() => serveur.expectOne((r) => r.url === '/api/notifications').flush({ ...alice, contenu: [], total: 0, nonLues: 0 }));
    await stable();
    expect(page.textContent).toContain('Aucune notification.');
  });

  it('ne présente aucune violation axe-core', async () => {
    expect(await violationsAccessibilite(page)).toEqual([]);
  });
});
