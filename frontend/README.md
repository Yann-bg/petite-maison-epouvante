# Frontend

Interface web de la plateforme de troc : catalogue public, espace membre (proposer un goodie, centres d'intérêt, notifications) et file de modération. C'est le seul canal des internautes et des membres ([architecture](../docs/02-poc/architecture.md)).

| | |
|---|---|
| Pile | Angular 22.3 (composants autonomes, sans zone.js, signaux), TypeScript 6 en mode strict, `angular-auth-oidc-client` 22.0.3 |
| Exigences | ENF-01 (authentification centralisée), ENF-07 (RGAA 4.1, français et anglais) ([exigences](../docs/02-poc/exigences.md)) |
| Stories | US-01, US-02, US-04, US-05, US-07 ([backlog](../docs/02-poc/backlog.md)) |
| Décision | [ADR 007](../docs/decisions/007-session-navigateur.md) : session OIDC dans le navigateur, jetons en mémoire |
| Image | nginx non root (UID 101), port 8080, CSP stricte à nonce |

## Pages

| Adresse | Accès | Contenu | Story |
|---|---|---|---|
| `/annonces?categorie=FILMS&page=2` | public | Annonces publiées, filtre par catégorie, pagination par liens | US-01 |
| `/annonces/{id}` | public | Détail d'une annonce ; « introuvable » distingué d'une panne | US-01 |
| `/proposer` | membre | Formulaire avec validation, résumé des erreurs, erreurs du service sur le bon champ | US-02 |
| `/centres-interet` | membre | Cases à cocher des 8 catégories, enregistrement de la liste complète | US-05 |
| `/notifications` | membre | Liste paginée, « marquer comme lue », pastille du nombre de non lues dans la navigation | US-07 |
| `/moderation` | modérateur | File à vérifier : validation, refus motivé, conflits (409) et auto-modération (403) expliqués | US-04 |
| `/acces-refuse`, toute autre adresse | public | Accès refusé, page introuvable | — |

Les paramètres d'adresse invalides (`?categorie=CUISINE`, `?page=-3`) sont ignorés au lieu de provoquer une erreur 400.

## Organisation du code

| Dossier | Contenu |
|---|---|
| `src/app/auth/` | Configuration OIDC, stockage des jetons, état de session, gardes de navigation |
| `src/app/api/` | Clients HTTP des deux API, modèles alignés sur les DTO des services, lecture des *Problem Details* (RFC 9457) |
| `src/app/i18n/` | Textes français et anglais (dictionnaire typé), service de langue |
| `src/app/shell/` | Titre de page traduit, zone de statut pour lecteurs d'écran, pagination, message de panne |
| `src/app/theme/` | Couleurs du thème : source unique, contraste vérifié par test |
| `src/app/annonces/`, `proposer/`, `notifications/`, `moderation/`, `pages/` | Pages, chargées à la demande |
| `src/app/testing/` | Aides de test : audit axe-core, données d'exemple |
| `nginx/` | Configuration du serveur : en-têtes de sécurité, nonce CSP, `config.json`, cache |

## Authentification

Le client Keycloak `epouvante-frontend` est **public** : Authorization Code avec PKCE S256, sans secret ([keycloak/README.md](../keycloak/README.md#client-epouvante-frontend)).

```mermaid
sequenceDiagram
    participant N as Navigateur (Angular)
    participant K as Keycloak
    participant A as API troc / notification
    N->>N: mémorise la page visée (sessionStorage)
    N->>K: /auth?response_type=code&code_challenge=S256…&ui_locales=fr
    K->>N: redirection vers / avec code et state
    N->>K: échange du code + vérificateur PKCE
    K->>N: jeton d'accès, jeton d'identité, jeton de rafraîchissement (gardés en mémoire)
    N->>N: vérifie signature, iss, aud, nonce ; restaure la page visée
    N->>A: Authorization: Bearer (chemins /api/troc et /api/notifications seulement)
```

| Point | Mise en œuvre | Preuve |
|---|---|---|
| Jetons hors du stockage du navigateur | `StockageJetons` garde en mémoire `authnResult`, `authzData`, `reusable_refresh_token`, `userData` ; seul l'état du flux (state, nonce, vérificateur PKCE) passe par `sessionStorage` | `stockage-jetons.spec.ts` |
| Rôles lus dans le jeton d'identité | `autoUserInfo: false` : `userinfo` ne porte pas les rôles ; `realm_access.roles` est lu dans le jeton d'identité, ignoré s'il est mal formé ou après expiration de la session | `session.spec.ts` ; côté realm, `leJetonDIdentitePorteLesRoles` et `leJetonDIdentiteDuModerateur` |
| Jeton envoyé à nos API seulement | `intercepteurJeton` : chemin `/api/troc` ou `/api/notifications`, suivi d'une barre ou de rien, puis intercepteur de la bibliothèque (`secureRoutes` sans barre finale, car la liste des notifications est appelée sur `/api/notifications` même) | `oidc.spec.ts` : vrai intercepteur, jeton présent sur `/api/notifications?page=0`, absent vers `https://pirate.example/…`, `//pirate.example/…`, `/api/trocs-pirates`, `/api/notifications-pirates`, Keycloak |
| Retour sur la page d'origine | Keycloak n'accepte qu'une adresse de retour exacte (la racine). La page visée est gardée en `sessionStorage`, puis restaurée seulement après une connexion réussie | `session.spec.ts` |
| Pas de redirection ouverte | Chemin de retour refusé s'il ne commence pas par `/` ou commence par `//` ou `/\`, ou s'il contient un caractère de contrôle (le navigateur supprime tabulations et sauts de ligne : `/\t/hote` deviendrait `//hote`) | `cheminDeRetour`, 12 cas |
| Rafraîchissement | Jeton de rafraîchissement 30 s avant l'expiration du jeton d'accès, sans iframe ; le realm le rend à usage unique | `oidc.spec.ts`, `rotationDuJetonDeRafraichissement` (realm) |
| Déconnexion | Révocation du jeton de rafraîchissement, puis fin de la session Keycloak | `session.spec.ts` |
| Garde de la modération | Confort d'affichage seulement : l'autorité reste le service troc (403 sans le rôle) | `gardes.spec.ts` |

Limite assumée ([ADR 007](../docs/decisions/007-session-navigateur.md)) : un rechargement de la page efface les jetons. Le membre clique sur « Se connecter », et Keycloak le reconnecte sans mot de passe tant que sa session SSO est active.

## Accessibilité (RGAA 4.1)

| Critère | Mise en œuvre | Preuve |
|---|---|---|
| 3.2, 3.3 Contrastes | Couleurs définies dans `theme.ts` et posées en variables CSS au démarrage ; chaque paire utilisée est listée et calculée (formule WCAG) : ≥ 4,5:1 pour le texte, ≥ 3:1 pour le focus et les bordures de champs | `theme.spec.ts` (23 paires) |
| 3.1 Information pas seulement par la couleur | État « Lue » ou « Non lue » écrit ; champ en erreur signalé par un texte et une bordure plus épaisse | `notifications-page.spec.ts` |
| 6.1 Liens et boutons explicites | « Valider « Masque » », « Marquer « … » comme lue » : chaque action nomme son annonce | `moderation-page.spec.ts` |
| 7.5 Messages de statut | Une seule zone `aria-live="polite"` ; un message répété est vidé puis reposé pour être relu ; pannes en `role="alert"` | `annonceur.spec.ts`, `app.spec.ts` |
| 8.3, 8.7 Langue | `lang` de la page suit la langue choisie ; le bouton de changement porte `lang="en"` ou `lang="fr"` | `langue.spec.ts`, `app.spec.ts` |
| 8.6 Titre de page | « [annonce –] page – site », traduit, mis à jour au changement de langue | `titre-traduit.spec.ts` |
| 11.1, 11.2, 11.5 Formulaires | Étiquettes liées, aides reliées par `aria-describedby`, groupes `fieldset`/`legend`, champs obligatoires annoncés | `proposer-page.spec.ts`, `centres-page.spec.ts` |
| 11.10, 11.11 Erreurs | Résumé des erreurs focalisé, avec un lien vers chaque champ ; erreurs du service affichées sur le champ concerné | `proposer-page.spec.ts` |
| 12.7 Lien d'évitement | Premier élément focalisable, vers `main#contenu` | `app.spec.ts` |
| 12.8 Ordre et gestion du focus | Focus sur le titre `h1` après chaque navigation ; sur le motif à l'ouverture d'un refus, rendu au bouton à l'annulation ; sur la notification traitée | `app.spec.ts`, `moderation-page.spec.ts`, `notifications-page.spec.ts` |
| 7.4 Changement de contexte | Le filtre de catégorie s'applique par un bouton, jamais à la sélection | `annonces-page.spec.ts` |
| Ensemble | Audit axe-core (WCAG 2.1 A et AA, bonnes pratiques) sur chaque page, y compris formulaire en erreur et refus ouvert | 9 audits (7 pages et les 2 pages d'information) ; un témoin prouve que l'audit détecte une image sans alternative, un champ sans étiquette et un bouton sans nom |

Aussi : boutons, liens de navigation et cases d'au moins 44 px de haut, grilles fluides (`minmax(min(100%, …))`) et navigation qui passe à la ligne, `prefers-reduced-motion` respecté (bougie de chargement et transitions figées). Polices servies par l'application elle-même (`public/polices/`, licence SIL OFL jointe) : IM Fell English pour les titres, Atkinson Hyperlegible Next pour le texte, Courier Prime pour les cotes et dates ; aucun appel à un CDN, la CSP garde `font-src 'self'`.

Ce que l'automatisation ne couvre pas : jsdom ne calcule pas la mise en page, et axe-core ne détecte qu'une partie des critères. Une revue manuelle reste à faire sur l'environnement déployé : clavier, lecteur d'écran (NVDA), zoom à 200 % et largeur de 320 px (critère 10.11).

## Langues

Français par défaut, anglais pour le magasin de Londres. Au premier accès, la langue est celle du navigateur ; le choix est ensuite mémorisé (`localStorage`). Le changement est immédiat, sans rechargement, et l'adresse ne change pas (les adresses de retour déclarées dans Keycloak restent exactes). La langue est transmise à Keycloak (`ui_locales`) : la page de connexion s'affiche dans la même langue.

Le dictionnaire est typé : une clé absente ou en trop dans une langue est une erreur de compilation, et un test vérifie qu'aucun texte n'est vide.

## Image et en-têtes HTTP

Mesures relevées avec `curl` sur l'image construite :

| En-tête ou mesure | Valeur |
|---|---|
| `Content-Security-Policy` | `default-src 'none'; script-src 'self' 'nonce-…'; style-src 'self' 'nonce-…'; img-src 'self' data:; font-src 'self'; connect-src 'self' <realm>/; manifest-src 'self'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'; object-src 'none'` |
| Nonce | `$request_id` de nginx (128 bits), différent à chaque réponse, identique dans l'en-tête et sur les 4 balises de `index.html` (posé par `ngCspNonce`) |
| `X-Content-Type-Options`, `X-Frame-Options` | `nosniff`, `DENY` |
| `Referrer-Policy`, `Permissions-Policy` | `strict-origin-when-cross-origin` ; caméra, micro, géolocalisation, paiement, USB interdits |
| `Cross-Origin-Opener-Policy`, `Cross-Origin-Resource-Policy` | `same-origin` |
| Cache | `index.html` : `no-cache` ; fichiers à empreinte : un an, `immutable` ; `config.json` : `no-store` |
| Intégrité | Attribut `integrity` (SHA-384) sur chaque script et feuille de style, y compris les modules chargés à la demande (`importmap`) |
| Utilisateur | `uid=101(nginx)` |
| Fichiers servis | Propriété de root, en lecture seule : `touch index.html` est refusé au processus nginx |
| Construction | `npm ci --ignore-scripts` (aucun script d'installation de paquet exécuté) ; CLI Angular du lockfile appelée directement, sans `npx` |

HSTS est posé par Traefik, qui termine TLS.

**Aucun style en ligne.** Les couleurs du thème sont posées par l'API CSSOM (`style.setProperty`), que la CSP n'interdit pas. Les styles des composants sont injectés par Angular avec le nonce.

## Configuration

`/config.json` est lu avant le démarrage d'Angular : la même image sert tous les environnements. En conteneur, nginx le génère à partir des variables d'environnement :

| Variable | Exemple | Rôle |
|---|---|---|
| `KEYCLOAK_EMETTEUR` | `https://auth.epouvante.local/realms/epouvante` | Émetteur du realm, comparé exactement à `iss` ; seule adresse externe autorisée par `connect-src` |
| `KEYCLOAK_CLIENT` | `epouvante-frontend` | Client public déclaré dans le realm |

Une configuration invalide (adresse non HTTPS hors `localhost`, adresse relative, client vide) est refusée (`configuration.spec.ts`) ; `main.ts` affiche alors un message et ne démarre pas Angular, de même si le fichier est absent, plutôt que de laisser une application à moitié fonctionnelle.

## Tests

```bash
npm ci
npx ng test --watch=false --coverage   # Vitest + jsdom
npx ng build                           # build de production
```

165 tests dans 19 fichiers, environ 6 s hors compilation. Couverture : 98,2 % des lignes, 96,7 % des branches (point d'entrée `main.ts` et aides de test exclus). Le rapport `coverage/frontend/lcov.info` est transmis à Sonar.

Les pages sont testées avec le **vrai routeur** (`RouterTestingHarness`, liaison des paramètres d'adresse) et un faux serveur HTTP (`HttpTestingController`) : chaque test vérifie la requête émise, puis le rendu pour une réponse, une erreur ou une liste vide.

**Contrôle par mutation.** Quatorze défauts ont été introduits un par un dans le code ; chacun a fait échouer au moins un test (et non la compilation) :

| Mutation | Détectée par |
|---|---|
| Filtre `intercepteurJeton` neutralisé | jeton envoyé à `/api/trocs-pirates` et `/api/notifications-pirates` |
| `secureRoutes` avec barre finale (`/api/notifications/`) | jeton absent sur `/api/notifications?page=0` : défaut constaté le 17/12 dans le navigateur (401 sur « Mes notifications »), non vu par les tests unitaires d'alors |
| Rôles lus sans vérifier que la session est active | session expirée |
| Chemin de retour `//hote` accepté | `cheminDeRetour` |
| Retour sur la page d'origine malgré une connexion échouée | `session.spec.ts` |
| Garde de modération ouverte à tout membre | `gardes.spec.ts` |
| Contrepartie vide envoyée pour un don | clients d'API et formulaire |
| 409 sans rechargement de la file | `moderation-page.spec.ts` |
| Motif de refus vide accepté (deux variantes) | `moderation-page.spec.ts` |
| Attribut `lang` figé | `langue.spec.ts`, **après correction du test**, qui passait grâce à la valeur laissée par un test précédent |
| Message identique non réannoncé | `annonceur.spec.ts` |
| Focus non déplacé après navigation | `app.spec.ts` |
| Audit axe-core qui ne remonte plus rien | témoin ajouté (`accessibilite.spec.ts`) : sans lui, cette mutation survivait |

## Lancement local

```bash
docker compose -f docker/compose.yaml up -d --wait     # Keycloak (depuis la racine du dépôt)
bash keycloak/comptes-dev.sh                           # alice, bruno (MEMBRE), modo (MODERATEUR)
# services troc (port 8080) et notification (port 8082) : voir leur README
cd frontend && npm ci && npx ng serve                  # http://localhost:4200
```

`ng serve` relaie `/api/troc` vers `localhost:8080` et `/api/notifications` vers `localhost:8082` (`proxy.conf.json`) : le navigateur ne voit qu'une origine, comme derrière l'Ingress, donc aucun CORS à ouvrir.

Image :

```bash
docker build -t epouvante-frontend:local frontend
docker run --rm -p 8080:8080 \
  -e KEYCLOAK_EMETTEUR=http://localhost:8180/realms/epouvante \
  -e KEYCLOAK_CLIENT=epouvante-frontend epouvante-frontend:local
```

Seules les origines `http://localhost:4200` et `https://epouvante.local` sont déclarées dans le realm : une connexion depuis `localhost:8080` est refusée par Keycloak, ce qui est attendu.
