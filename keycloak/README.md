# Keycloak : realm `epouvante`

Serveur d'identité de la plateforme ([ADR 001](../docs/decisions/001-keycloak.md)). Il gère les comptes et les rôles, et délivre les jetons que les services troc et notification vérifient sans le rappeler.

| | |
|---|---|
| Version | Keycloak **26.8.3** (`quay.io/keycloak/keycloak:26.8.3`), la même en développement, dans les tests et en cluster (image optimisée construite à partir de celle-ci, voir [Dockerfile](Dockerfile)) |
| Exigences | ENF-01 (authentification centralisée, rôles), ENF-03 (RGPD), ENF-07 (français et anglais) ([exigences](../docs/02-poc/exigences.md)) |
| Stories | Toutes : `MEMBRE` pour US-02, US-05 à US-07 ; `MODERATEUR` pour US-04 ([backlog](../docs/02-poc/backlog.md)) |

## Contenu du dossier

| Élément | Rôle |
|---|---|
| [`realm/epouvante-realm.json`](realm/epouvante-realm.json) | **Source unique** de la configuration du realm, importée au premier démarrage |
| [`comptes-dev.sh`](comptes-dev.sh) | Comptes de démonstration `alice`, `bruno` (MEMBRE) et `modo` (MODERATEUR), poste local seulement |
| [`Dockerfile`](Dockerfile) | Image du cluster : Keycloak préconstruit pour PostgreSQL (`kc.sh build`), démarré avec `start --optimized` sur une racine en lecture seule |
| [`config-cli.properties`](config-cli.properties) | Réglages de keycloak-config-cli, qui réapplique le realm en cluster ; lus à la fois par le Job Kubernetes et par `ImportIdempotentIT` |
| `src/test/` | Tests du realm : un Keycloak réel importe le fichier, puis on vérifie son comportement (« CI keycloak ») |

## Le realm en un coup d'œil

```mermaid
flowchart LR
    U[Navigateur<br/>interface Angular] -- "code + PKCE (S256)" --> K[Keycloak<br/>realm epouvante]
    K -- "jeton d'accès<br/>aud = troc, notification<br/>realm_access.roles" --> U
    U -- Bearer --> T[Service troc<br/>vérifie aud = troc]
    U -- Bearer --> N[Service notification<br/>vérifie aud = notification]
    T -. "clés publiques (JWKS)" .-> K
    N -. "clés publiques (JWKS)" .-> K
```

### Client `epouvante-frontend`

L'interface Angular est une application monopage : elle ne peut pas garder de secret. C'est donc un **client public**, et le seul flux autorisé est **Authorization Code avec PKCE** (RFC 7636 ; recommandation de l'OAuth 2.0 Security Best Current Practice, RFC 9700).

| Réglage | Valeur | Raison |
|---|---|---|
| Type | public, sans secret | Rien à protéger dans le navigateur ni dans le dépôt |
| Flux autorisé | `standardFlowEnabled` (code) | — |
| PKCE | obligatoire, méthode `S256` seulement | Un code intercepté (journal, historique, application malveillante) est inutilisable sans le vérificateur |
| Flux implicite | désactivé | Le jeton passerait dans l'URL (historique, en-tête `Referer`) |
| Mot de passe direct (`password`) | désactivé | Le client verrait le mot de passe ; ce flux est retiré d'OAuth 2.1 |
| Adresses de retour | `http://localhost:4200/`, `https://epouvante.local/`, **exactes, sans joker** | Un joker permettrait de détourner le code vers une page contrôlée par un attaquant |
| `fullScopeAllowed` | `false` ; seuls `MEMBRE` et `MODERATEUR` sont transmis | Le jeton ne porte aucun autre rôle (`default-roles-epouvante`, rôles techniques) |

### Jeton d'accès

Jeton réel d'un membre, obtenu par les tests :

```json
{
  "iss": "http://localhost:8180/realms/epouvante",
  "aud": ["troc", "notification"],
  "sub": "b9a5b410-0597-4a7e-807e-d3b3d0740de4",
  "azp": "epouvante-frontend",
  "typ": "Bearer",
  "realm_access": { "roles": ["MEMBRE"] },
  "scope": "openid notification troc",
  "exp": 1797414083, "iat": 1797413783, "auth_time": 1797413783
}
```

| Revendication | Fournie par | Lue par |
|---|---|---|
| `aud` | portées `troc` et `notification` (mappers d'audience), attachées au client | Chaque service n'accepte que les jetons qui le désignent (`audiences: troc` ou `notification` dans `application.yaml`) |
| `realm_access.roles` | portée `roles` | `ConvertisseurRolesKeycloak` : `MEMBRE` devient `ROLE_MEMBRE` |
| `sub` | portée `basic` | Identifiant du membre : auteur d'une annonce, destinataire d'une notification |

**Minimisation (RGPD).** Le jeton d'accès ne contient **ni e-mail, ni nom, ni pseudonyme** : les API n'en ont pas besoin, et un jeton finit souvent dans un journal. Le pseudonyme (`preferred_username`) n'est placé que dans le jeton d'identité, destiné à l'interface. Aucune portée n'est créée implicitement : le fichier déclare toutes celles du realm (`basic`, `roles`, `profil-affichage`, `troc`, `notification`), on voit donc dans le fichier tout ce que les jetons peuvent contenir.

Pourquoi une audience par service : un jeton émis pour un service ne doit pas être rejoué contre un autre. Les deux audiences figurent dans le jeton de l'interface parce qu'elle appelle les deux API. Un futur client (back-office, application mobile) n'obtiendra que les portées qui lui sont attachées.

### Rôles

| Rôle | Attribution | Contenu |
|---|---|---|
| `MEMBRE` | automatique à l'inscription (rôle par défaut du realm) | Publier une annonce, régler ses centres d'intérêt, lire ses notifications |
| `MODERATEUR` | par un administrateur | **Composite de `MEMBRE`** : un modérateur est aussi un membre, sans double attribution |

Le rôle par défaut `default-roles-epouvante` ne contient que `MEMBRE` : ni `offline_access` (jetons de longue durée inutiles pour une application monopage), ni rôles du compte.

### Comptes et sessions

| Réglage | Valeur | Raison |
|---|---|---|
| Inscription | libre | Tout internaute peut devenir membre (EF du contexte) |
| Profil utilisateur | identifiant (pseudonyme) et e-mail **seulement** ; prénom et nom retirés | Minimisation : la plateforme n'a pas besoin de l'identité civile |
| Politique de mots de passe | `length(12) and maxLength(128) and notUsername and notEmail and passwordHistory(3)` | Longueur plutôt que règles de composition (NIST SP 800-63B). Avec la temporisation ci-dessous, 12 caractères, même tous en minuscules, donnent environ 56 bits d'entropie, au-dessus des 50 bits que la CNIL demande quand l'accès est temporisé après des échecs (délibération n° 2022-100). Le maximum borne le coût du hachage |
| Force brute | 5 échecs : blocage temporaire, de 1 min à 15 min ; deux échecs en moins d'une seconde : 1 min | Le blocage est temporaire : un attaquant ne peut pas bloquer définitivement le compte d'un membre. Le message reste « identifiant ou mot de passe invalide » : il ne révèle pas le blocage |
| Jeton d'accès | 5 minutes | Un jeton volé expire vite ; il n'est pas révocable par les services, qui le vérifient localement |
| Session | 30 min d'inactivité, 10 h au plus | — |
| Jeton de rafraîchissement | à usage unique (rotation) | Un jeton volé puis rejoué est refusé, et la réutilisation est détectable |
| HTTPS | exigé hors adresses privées (`sslRequired: external`) | Le poste local reste en HTTP ; tout accès public passe par TLS (Traefik, cert-manager) |
| Langues | français (par défaut) et anglais | ENF-07 : magasin de Londres |
| Journal des événements | connexions et actions d'administration, conservés 30 jours ; détail des requêtes d'administration non conservé | Traçabilité des connexions sans conserver de données au-delà du besoin |
| `admin-cli` | **désactivé** dans ce realm | Il accepterait le mot de passe d'un membre (flux `password`). L'administration passe par le realm `master` |

## Pourquoi un fichier écrit à la main plutôt qu'un export complet

Un export de la console d'administration fait plusieurs milliers de lignes de valeurs par défaut, illisibles en revue de PR. Surtout, il contient les **clés privées de signature** du realm, et parfois des comptes avec l'empreinte de leur mot de passe : versionné dans un dépôt public, il permettrait de forger des jetons acceptés par les services.

Le fichier versionné ne déclare donc que ce qui diffère des valeurs par défaut, sans clé ni compte : Keycloak génère les clés au premier démarrage. `FichierRealmTest` refuse un fichier qui contiendrait des comptes, des fournisseurs de clés ou un secret.

## Lancement local

```bash
cp docker/.env.example docker/.env          # puis remplacer chaque valeur (fichier ignoré par Git)
docker compose -f docker/compose.yaml up -d --wait
bash keycloak/comptes-dev.sh                # alice, bruno (MEMBRE) et modo (MODERATEUR)
```

| Adresse | Usage |
|---|---|
| `http://localhost:8180/realms/epouvante` | Émetteur attendu par défaut par les services (`KEYCLOAK_EMETTEUR`) |
| `http://localhost:8180/realms/epouvante/account` | Espace du membre : mot de passe, sessions ouvertes |
| `http://localhost:8180/admin` | Console d'administration (compte `KEYCLOAK_ADMIN` de `docker/.env`) |

Le port n'est publié que sur `127.0.0.1`. Le realm est importé au premier démarrage seulement : après une modification du fichier, `docker compose -f docker/compose.yaml down -v` puis `up` le réimporte (les comptes de démonstration sont alors à recréer).

## Tests

```bash
cd keycloak
./mvnw verify      # FichierRealmTest (sans Docker), puis RealmEpouvanteIT et ImportIdempotentIT (Keycloak réel, Testcontainers)
./mvnw test        # FichierRealmTest seulement
```

`RealmEpouvanteIT` démarre Keycloak 26.8.3, importe le fichier exactement comme `docker/compose.yaml`, crée ses comptes par l'API d'administration (mots de passe tirés au hasard, rien de versionné), puis **rejoue la connexion d'un navigateur** : demande d'autorisation, formulaire de connexion, redirection porteuse du code, échange du code avec le vérificateur PKCE.

| Groupe | Ce qui est vérifié |
|---|---|
| Jeton d'accès | Émetteur ; audiences `troc` et `notification` ; `sub` ; un nouveau compte n'a que `MEMBRE` ; ni e-mail, ni nom, ni pseudonyme ; durée de 5 minutes ; pseudonyme dans le jeton d'identité seulement |
| Jeton d'identité | Porte `realm_access.roles` (`MEMBRE` pour un membre, `MEMBRE` et `MODERATEUR` pour un modérateur) : l'interface lit les rôles **dans le jeton d'identité**, car `userinfo` ne les fournit pas (`userinfo.token.claim: false`) |
| Modérateur | `MODERATEUR` donne aussi `MEMBRE`, **même quand le rôle par défaut est retiré** |
| Validation par les services | Le jeton passe la **même validation que les services** (Spring Security : `NimbusJwtDecoder`, RS256 via JWKS, émetteur, audience), pour `troc` et pour `notification` ; un jeton d'identité est refusé |
| Client `epouvante-frontend` | Sans PKCE : refus ; PKCE `plain` : refus ; flux implicite : refus ; adresse de retour non déclarée : refus **sans redirection** ; code présenté avec un autre vérificateur : `invalid_grant` ; code rejoué : `invalid_grant` ; flux `password` : `unauthorized_client` ; `admin-cli` : `invalid_client` |
| Session | Jeton de rafraîchissement rejoué : `invalid_grant` |
| Mots de passe | 11 caractères, vide, espaces, plus de 128, égal à l'identifiant, égal à l'e-mail, déjà utilisé : refus ; 12 caractères : accepté |
| Force brute | Après 5 échecs, le bon mot de passe est refusé et Keycloak signale le compte bloqué, mais la page affiche **le même message** qu'un mauvais mot de passe ; un compte témoin sans échec n'est pas bloqué |

40 tests : 5 sans Docker, 31 sur le realm importé (environ 40 s en plus du démarrage du conteneur), 4 sur l'import idempotent (85 s, mesuré le 16/12/2026).

**Contrôle par mutation.** Sept réglages ont été dégradés dans une copie du fichier, puis la suite relancée :

| Mutation | Test qui échoue |
|---|---|
| Attribut PKCE retiré du client | `pkceObligatoire`, `pkcePlainRefuse` (et `FichierRealmTest`) |
| Portée `troc` retirée du client | `estEmisPourLesDeuxServices`, `leJetonDAccesEstAccepte[troc]` |
| Politique ramenée à 8 caractères | `tropCourt` |
| Protection contre la force brute désactivée | `blocageApresCinqEchecs` |
| Rotation du jeton de rafraîchissement désactivée | `rotationDuJetonDeRafraichissement` |
| `MODERATEUR` non composite | `unModerateurEstAussiMembre`, **après correction du test** |
| Rôles retirés du jeton d'identité (`id.token.claim: false`) | `leJetonDIdentitePorteLesRoles`, `leJetonDIdentiteDuModerateur` |

La dernière mutation n'était d'abord pas détectée. Le compte modérateur de test recevait `MEMBRE` par son rôle par défaut, et le test passait même sans composite. Le test retire désormais le rôle par défaut avant de vérifier.

### Import idempotent

Au premier démarrage, l'import intégré à Keycloak crée le realm, puis l'ignore s'il existe déjà. Une modification du fichier, ou une modification faite à la main dans la console, resterait donc en place sans que personne le sache. En cluster, le fichier est réappliqué après **chaque** synchronisation d'Argo CD par [keycloak-config-cli](https://github.com/adorsys/keycloak-config-cli) 6.6.0. C'est un Job lancé en crochet `PostSync`, dans [k8s/app/base/keycloak.yaml](../k8s/app/base/keycloak.yaml).

`ImportIdempotentIT` lance l'image de keycloak-config-cli contre un Keycloak réel, avec les réglages de [`config-cli.properties`](config-cli.properties) :

| Test | Vérifie |
|---|---|
| `creeLeRealm` | Un realm absent est créé : chaque réglage simple du fichier se retrouve dans Keycloak, PKCE `S256` compris |
| `corrigeUneDerive` | Durée du jeton passée à 3 600 s, protection contre la force brute désactivée, politique ramenée à 4 caractères, adresse de retour pirate ajoutée : tout est rétabli au passage suivant |
| `conserveComptesEtCles` | Un compte créé entre deux passages existe toujours ; les clés de signature (identifiants `kid` du JWKS) sont inchangées, donc les jetons en cours restent valides |
| `reapplicationSansEffet` | Deux passages successifs laissent le realm et ses clients identiques |

**Défaut trouvé par le test.** Avec ses réglages par défaut, keycloak-config-cli garde une empreinte du fichier et saute l'import si le fichier n'a pas changé. La dérive n'était alors **pas** corrigée : `corrigeUneDerive` échouait (`but was: "length(4)"`). `IMPORT_CACHE_ENABLED=false` force l'application à chaque passage, et les 4 tests passent.

Mesuré en cluster : la durée du jeton, modifiée à la main à 3 600 s, revient à 300 s après le Job (contrôle F1 de [k8s/verifier.sh](../k8s/verifier.sh)).

Pourquoi un module de tests séparé plutôt que des tests dans chaque service : le realm est un composant à part entière, partagé par les deux services. Ses tests tournent dans leur propre job (« CI keycloak »), seulement quand `keycloak/` ou la CI change. Les services, eux, vérifient déjà qu'ils refusent un jeton mal formé (`SecuriteApiIT`), avec des jetons au même format que ceux de Keycloak.

## Limites du POC et suites prévues

| Limite | Suite |
|---|---|
| Pas de serveur SMTP : ni vérification de l'e-mail, ni mot de passe oublié | Activer `verifyEmail` et `resetPasswordAllowed` avec un relais SMTP hébergé dans l'UE ([plan de remédiation](../docs/03-securite/plan-remediation.md)) |
| Mots de passe compromis non refusés | Politique `passwordBlacklist` alimentée par une liste de mots de passe divulgués |
| Pas de double authentification | OTP ou WebAuthn, au moins exigé pour `MODERATEUR` |
| `start-dev` (base H2, HTTP) sur le poste local | Fait en cluster ([k8s/](../k8s/README.md#keycloak-en-cluster)) : `start --optimized`, base PostgreSQL dédiée en TLS vérifié, `KC_HOSTNAME=https://auth.epouvante.local`, TLS terminé par Traefik, console d'administration non routée. Contrôles C8, C9 et D3 |
| Image `keycloak:26.8.3` (Trivy 0.77, 16/12/2026) : 0 vulnérabilité HIGH ou CRITICAL corrigible ; 1 HIGH sans correctif, `CVE-2026-91403` (JDK 21 de l'image, retrait de confiance de certificats d'AC eMudhra, statut Red Hat « will_not_fix ») | Pas d'exposition directe : Keycloak n'établit pas de connexion TLS sortante dans le POC. Point repris dans l'[analyse de sécurité](../docs/03-securite/analyse-v1.md) ; scan de l'image dans la CI avec l'étape « images » |
| Sur le poste local, l'import intégré ne crée le realm que s'il n'existe pas | Corrigé en cluster par l'[import idempotent](#import-idempotent). En local : `docker compose -f docker/compose.yaml down -v` pour repartir du fichier |
