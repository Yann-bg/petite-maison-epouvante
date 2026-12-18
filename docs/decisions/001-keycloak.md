# ADR 001 : Keycloak comme serveur d'identité

- **Statut** : acceptée
- **Date** : 2026-12-16
- **Mise en œuvre** : [keycloak/](../../keycloak/README.md) (realm versionné et ses tests)

## Contexte

La sécurité est une « contrainte forte » du contexte. ENF-01 demande une authentification centralisée, des autorisations par rôle et des échanges chiffrés ([exigences](../02-poc/exigences.md)). Dans le POC :

- l'interface Angular (application monopage) authentifie les membres ;
- deux services (troc, notification) vérifient chaque requête, **sans appeler** le serveur d'identité à chaque fois (disponibilité, latence : ENF-04) ;
- deux rôles : `MEMBRE` (inscription libre) et `MODERATEUR` (US-04).

D'autres contraintes pèsent sur le choix :
- **RGPD et hébergement dans l'UE** (ENF-03) : les comptes des membres sont des données personnelles ;
- **interface bilingue** (ENF-07), pages de connexion comprises ;
- **équipe de 3 personnes** : pas de développement maison de l'inscription, du mot de passe oublié ou de la protection contre la force brute ;
- **tout en code** : la configuration doit être versionnée, relue en PR et testée dans la CI, comme le reste (GitOps, ADR 005 à venir) ;
- **évolutions** : double authentification pour l'équipe, connexion par un compte existant (Google, Apple) pour les membres, back-office (v2).

## Options étudiées

| Critère | **Keycloak** (auto-hébergé) | Service SaaS (Auth0/Okta, Microsoft Entra External ID) | Spring Authorization Server (développé par l'équipe) | Zitadel ou Authentik (auto-hébergés) |
|---|---|---|---|---|
| OIDC, Authorization Code + PKCE, JWT RS256 + JWKS | ✅ | ✅ | ✅ | ✅ |
| Données dans l'UE, sans transfert hors UE | ✅ hébergé dans notre cluster | ⚠️ Région UE possible, mais fournisseur soumis au droit américain (Cloud Act) : analyse d'impact et clauses à prévoir | ✅ | ✅ |
| Inscription, mot de passe oublié, force brute, politique de mots de passe, journal des connexions | ✅ fournis | ✅ fournis | ❌ à développer et à maintenir | ✅ fournis |
| Pages de connexion en français et en anglais | ✅ | ✅ | ❌ à développer | ✅ |
| Double authentification (OTP, WebAuthn), fédération (Google, Apple) | ✅ | ✅ | ❌ à développer | ✅ |
| Configuration versionnée et testable | ✅ import de realm (JSON), API d'administration | ⚠️ par API ou Terraform, pas de conteneur local identique pour les tests | ✅ c'est du code | ✅ |
| Test dans la CI avec le vrai serveur | ✅ image officielle, Testcontainers | ❌ dépend d'un locataire distant | ✅ | ✅ |
| Coût | Licence libre (Apache 2.0) ; coût d'exploitation | Payant au nombre d'utilisateurs actifs, croît avec la communauté | Temps de développement | Licence libre ; coût d'exploitation |
| Maturité, communauté | Projet de la CNCF, très répandu, documentation abondante | Élevée | Bibliothèque Spring officielle, mais tout le reste est à faire | Plus jeunes, communauté plus réduite |
| Empreinte | JVM : la plus lourde des options auto-hébergées | Aucune | Une application Spring de plus | Légère (Go pour Zitadel) |
| Compétences | Standard du marché : recrutement et formation faciles | Faciles à prendre en main | Demande une expertise OAuth pointue | À acquérir |

## Décision

**Keycloak 26.8, auto-hébergé, configuré par un realm versionné et testé.**

La raison déterminante est le cumul de trois critères que seul Keycloak réunit pleinement : **données dans notre hébergement UE**, **fonctions de sécurité prêtes à l'emploi** (inscription, force brute, politique de mots de passe, MFA, fédération), et **même serveur en local, dans la CI et en production**. Ce dernier point permet de tester la configuration elle-même, pas seulement les services.

Règles retenues (détail et justification de chaque réglage : [keycloak/README.md](../../keycloak/README.md)) :

1. **Un realm `epouvante`**, décrit par un fichier JSON écrit à la main (`keycloak/realm/epouvante-realm.json`). Ce n'est pas un export complet : un export contiendrait les clés privées de signature du realm.
2. **Un client public `epouvante-frontend`**, uniquement Authorization Code + PKCE `S256`. Flux implicite et mot de passe direct désactivés, adresses de retour exactes. `admin-cli` est désactivé dans ce realm.
3. **Une audience par API** (`troc`, `notification`), ajoutée par une portée dédiée. Chaque service refuse un jeton qui ne le désigne pas.
4. **Rôles du realm** `MEMBRE` (rôle par défaut) et `MODERATEUR` (composite de `MEMBRE`), transmis dans `realm_access.roles`. Seuls ces deux rôles peuvent figurer dans le jeton (`fullScopeAllowed: false`).
5. **Minimisation** : le jeton d'accès ne porte que l'identifiant opaque `sub`, et le profil utilisateur se limite au pseudonyme et à l'e-mail.
6. **Comptes protégés** : 12 caractères au moins, ni identifiant ni e-mail, pas de réutilisation des 3 derniers ; blocage temporaire après 5 échecs ; jeton d'accès de 5 minutes ; rotation du jeton de rafraîchissement.
7. **Vérification locale par les services** : signature RS256 avec les clés publiques (JWKS, mises en cache), émetteur, audience, expiration. Keycloak n'est pas appelé à chaque requête.

## Conséquences

- ✅ **Configuration prouvée** : 40 tests (« CI keycloak ») importent le fichier dans un Keycloak réel et rejouent la connexion d'un navigateur. Ils vérifient le format du jeton, les flux refusés, la politique de mots de passe et la force brute. Un contrôle par mutation a montré que chaque réglage clé est couvert par au moins un test.
- ✅ Les jetons passent la même validation que les services (Spring Security, mêmes règles), vérifiée dans les tests du realm.
- ✅ Les évolutions (MFA, connexion Google ou Apple, back-office) sont des réglages du realm, sans code dans les services.
- ✅ Une courte panne de Keycloak n'interrompt pas les requêtes : les services vérifient les jetons sans l'appeler, avec ses clés publiques gardées en cache. Les nouvelles connexions et les rafraîchissements échouent, donc au-delà de la durée d'un jeton (5 min) les membres doivent attendre son retour.
- ⚠️ **Composant critique à exploiter** : sans Keycloak, aucune nouvelle connexion. En cluster ([k8s/](../../k8s/README.md#keycloak-en-cluster)) : mode production sur une racine en lecture seule, base PostgreSQL dédiée ([ADR 002](002-base-par-service.md)), 2 réplicas dans la variante `base` (1 sur Minikube). Reste à suivre les mises à jour de sécurité (scan Trivy de l'image dans la CI).
- ✅ **Dérive de configuration corrigée** : l'import intégré de Keycloak ne crée le realm que s'il n'existe pas. En cluster, keycloak-config-cli réapplique donc le fichier après chaque synchronisation d'Argo CD. Les 4 tests `ImportIdempotentIT` prouvent que la dérive est corrigée et que comptes et clés de signature sont conservés. Sur le cluster, une modification manuelle de la durée du jeton est annulée au passage suivant ([import idempotent](../../keycloak/README.md#import-idempotent)). Les modifications par la console restent proscrites : elles sont annulées.
- ⚠️ **Jeton non révocable avant expiration** : un jeton d'accès volé reste valable au plus 5 minutes. C'est le prix de la vérification locale, et cette durée courte le limite.
- ⚠️ Pas de SMTP dans le POC : ni vérification de l'e-mail ni mot de passe oublié. Mots de passe divulgués non refusés, pas de MFA. Ces points sont repris dans le plan de remédiation.
