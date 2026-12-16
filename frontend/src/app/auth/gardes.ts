import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';

import { Session } from './session';

/** Pages membres : un internaute part se connecter, puis revient sur la page visée. */
export const connexionRequise: CanActivateFn = (_route, etat) => {
  const session = inject(Session);
  if (session.connecte()) {
    return true;
  }
  session.connecter(etat.url);
  return false;
};

/**
 * Modération : confort d'affichage seulement. L'autorité reste le service troc, qui vérifie le rôle dans le
 * jeton d'accès signé (403) ; contourner cette garde ne donne accès à aucune donnée.
 */
export const moderateurRequis: CanActivateFn = (route, etat) => {
  const session = inject(Session);
  if (!session.connecte()) {
    return connexionRequise(route, etat);
  }
  return session.estModerateur() ? true : inject(Router).parseUrl('/acces-refuse');
};
