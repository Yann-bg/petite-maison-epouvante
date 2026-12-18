import { Injectable } from '@angular/core';
import { AbstractSecurityStorage } from 'angular-auth-oidc-client';

/**
 * Entrées de l'état OIDC qui sont des secrets ou des données personnelles : jetons d'accès, d'identité et de
 * rafraîchissement, revendications de l'utilisateur. Elles ne quittent jamais la mémoire de la page.
 */
const SECRETS: ReadonlySet<string> = new Set(['authnResult', 'authzData', 'reusable_refresh_token', 'userData']);

const PREFIXE = 'epouvante.oidc.';

type Etat = Record<string, unknown>;

/**
 * Stockage de l'état de la bibliothèque OIDC, partagé en deux :
 *
 * - en mémoire : les jetons et les revendications. Aucun jeton n'est écrit dans {@code localStorage} ni
 *   {@code sessionStorage}, qu'un script injecté lirait d'un coup et qui survivent à la fermeture de l'onglet ;
 * - en {@code sessionStorage} : les valeurs à usage unique de la connexion (vérificateur PKCE, state, nonce,
 *   document de découverte). Elles doivent survivre à la redirection vers Keycloak, qui recharge la page.
 *
 * Conséquence assumée : un rechargement perd les jetons. La session Keycloak (cookie de Keycloak, 30 min
 * d'inactivité) reconnecte alors le membre sans lui redemander son mot de passe.
 */
@Injectable({ providedIn: 'root' })
export class StockageJetons extends AbstractSecurityStorage {
  private readonly memoire = new Map<string, Etat>();

  read(cle: string): string | null {
    const enMemoire = this.memoire.get(cle);
    const enSession = sessionStorage.getItem(PREFIXE + cle);
    if (enMemoire === undefined && enSession === null) {
      return null;
    }
    return JSON.stringify({ ...(enSession ? (JSON.parse(enSession) as Etat) : {}), ...enMemoire });
  }

  write(cle: string, valeur: string): void {
    const secrets: Etat = {};
    const transitoires: Etat = {};
    for (const [nom, contenu] of Object.entries(JSON.parse(valeur) as Etat)) {
      (SECRETS.has(nom) ? secrets : transitoires)[nom] = contenu;
    }
    this.memoire.set(cle, secrets);
    sessionStorage.setItem(PREFIXE + cle, JSON.stringify(transitoires));
  }

  remove(cle: string): void {
    this.memoire.delete(cle);
    sessionStorage.removeItem(PREFIXE + cle);
  }

  clear(): void {
    this.memoire.clear();
    Object.keys(sessionStorage)
      .filter((cle) => cle.startsWith(PREFIXE))
      .forEach((cle) => sessionStorage.removeItem(cle));
  }
}
