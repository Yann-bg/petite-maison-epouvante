import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { ActivatedRouteSnapshot, Router, RouterStateSnapshot, UrlTree } from '@angular/router';

import { connexionRequise, moderateurRequis } from './gardes';
import { Session } from './session';

describe('gardes de navigation', () => {
  const connecte = signal(false);
  const moderateur = signal(false);
  const session = { connecte, estModerateur: moderateur, connecter: vi.fn() };
  const etat = { url: '/moderation?page=2' } as RouterStateSnapshot;
  const route = {} as ActivatedRouteSnapshot;

  beforeEach(() => {
    connecte.set(false);
    moderateur.set(false);
    session.connecter.mockClear();
    TestBed.configureTestingModule({ providers: [{ provide: Session, useValue: session }] });
  });

  const executer = (garde: typeof connexionRequise) => TestBed.runInInjectionContext(() => garde(route, etat));

  it('envoie un internaute vers Keycloak, avec retour sur la page visée', () => {
    expect(executer(connexionRequise)).toBe(false);
    expect(executer(moderateurRequis)).toBe(false);
    expect(session.connecter).toHaveBeenCalledWith('/moderation?page=2');
  });

  it('laisse passer un membre connecté sur les pages membres', () => {
    connecte.set(true);
    expect(executer(connexionRequise)).toBe(true);
  });

  it('redirige un membre sans le rôle MODERATEUR vers la page d’accès refusé', () => {
    connecte.set(true);
    const resultat = executer(moderateurRequis);
    expect(resultat).toBeInstanceOf(UrlTree);
    expect(TestBed.inject(Router).serializeUrl(resultat as UrlTree)).toBe('/acces-refuse');
    expect(session.connecter).not.toHaveBeenCalled();
  });

  it('laisse passer un modérateur', () => {
    connecte.set(true);
    moderateur.set(true);
    expect(executer(moderateurRequis)).toBe(true);
  });
});
