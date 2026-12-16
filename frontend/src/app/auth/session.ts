import { DOCUMENT } from '@angular/common';
import { Injectable, computed, inject } from '@angular/core';
import { OidcSecurityService } from 'angular-auth-oidc-client';
import { firstValueFrom } from 'rxjs';

import { Langue } from '../i18n/langue';

const CLE_RETOUR = 'epouvante.retour';

/**
 * État de connexion vu par l'interface.
 *
 * Les revendications viennent du jeton d'identité (autoUserInfo désactivé) : c'est lui qui porte
 * realm_access.roles dans le realm « epouvante ». Le rôle ne sert qu'à afficher ou masquer la modération ;
 * l'autorisation réelle est faite par le service troc sur le jeton d'accès (403 sinon).
 */
@Injectable({ providedIn: 'root' })
export class Session {
  private readonly oidc = inject(OidcSecurityService);
  private readonly langue = inject(Langue);
  private readonly document = inject(DOCUMENT);

  readonly connecte = computed(() => this.oidc.authenticated().isAuthenticated);

  private readonly revendications = computed<Record<string, unknown>>(() => {
    const donnees: unknown = this.oidc.userData().userData;
    return this.connecte() && estObjet(donnees) ? donnees : {};
  });

  readonly pseudonyme = computed(() => {
    const valeur = this.revendications()['preferred_username'];
    return typeof valeur === 'string' ? valeur : null;
  });

  readonly estModerateur = computed(() => this.rolesDuRealm().includes('MODERATEUR'));

  /**
   * Appelé avant le premier routage : traite le retour de Keycloak (échange du code, vérification du state,
   * du nonce et de la signature), puis replace l'adresse sur la page d'où l'utilisateur est parti. Keycloak
   * n'accepte qu'une adresse de retour exacte (la racine) : le chemin d'origine est donc gardé côté client.
   */
  async demarrer(): Promise<void> {
    const retour = cheminDeRetour(lireRetour());
    try {
      sessionStorage.removeItem(CLE_RETOUR);
    } catch {
      // Stockage indisponible : rien à nettoyer
    }
    try {
      const resultat = await firstValueFrom(this.oidc.checkAuth());
      if (resultat.isAuthenticated && retour !== null) {
        this.document.defaultView?.history.replaceState(null, '', retour);
      }
    } catch {
      // Keycloak injoignable : l'application démarre en anonyme, le catalogue reste consultable
    }
  }

  /** @param retour page à rouvrir après la connexion ; par défaut, la page courante */
  connecter(retour?: string): void {
    const { pathname, search, hash } = this.document.location;
    try {
      sessionStorage.setItem(CLE_RETOUR, retour ?? pathname + search + hash);
    } catch {
      // Stockage indisponible : retour à l'accueil après connexion
    }
    this.oidc.authorize(undefined, { customParams: { ui_locales: this.langue.courante() } });
  }

  /** Révoque le jeton de rafraîchissement auprès de Keycloak, puis termine la session SSO. */
  deconnecter(): void {
    this.oidc.logoffAndRevokeTokens().subscribe();
  }

  private rolesDuRealm(): readonly string[] {
    const acces = this.revendications()['realm_access'];
    const roles = estObjet(acces) ? acces['roles'] : undefined;
    return Array.isArray(roles) ? roles.filter((role): role is string => typeof role === 'string') : [];
  }
}

/**
 * Chemin interne sûr, ou null. Refuse tout ce qu'un navigateur interpréterait comme une autre origine
 * (« //hote », « /\\hote », schéma, caractères de contrôle) : la valeur vient d'un stockage que la page peut écrire.
 */
export function cheminDeRetour(valeur: string | null): string | null {
  if (valeur === null || !valeur.startsWith('/') || valeur.startsWith('//') || valeur.startsWith('/\\')) {
    return null;
  }
  // Le navigateur retire tabulations et sauts de ligne d'une adresse : « /\t/hote » deviendrait « //hote »
  const controle = Array.from(valeur).some((c) => c.charCodeAt(0) < 0x20 || c.charCodeAt(0) === 0x7f);
  return controle ? null : valeur;
}

function lireRetour(): string | null {
  try {
    return sessionStorage.getItem(CLE_RETOUR);
  } catch {
    return null;
  }
}

function estObjet(valeur: unknown): valeur is Record<string, unknown> {
  return typeof valeur === 'object' && valeur !== null && !Array.isArray(valeur);
}
