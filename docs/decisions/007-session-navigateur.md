# ADR 007 : session OIDC dans le navigateur, jetons en mémoire

- **Statut** : acceptée
- **Date** : 2026-12-16
- **Liée à** : [ADR 001](001-keycloak.md) (Keycloak, client public `epouvante-frontend`)

## Contexte

L'interface Angular appelle les API troc et notification avec un jeton d'accès Keycloak. Elle doit aussi savoir qui est connecté (pseudonyme) et si l'utilisateur est modérateur, pour afficher ou non la file de modération (US-04).

Contraintes :

- l'application est **monopage** : elle ne peut garder aucun secret, d'où un client public avec Authorization Code et PKCE ([ADR 001](001-keycloak.md)) ;
- un jeton volé permet d'agir au nom du membre pendant sa durée de vie : 5 minutes pour le jeton d'accès, jusqu'à 30 minutes d'inactivité pour le jeton de rafraîchissement ;
- la principale menace côté navigateur est une injection de script (XSS) : tout ce qu'un script de la page peut lire, un script injecté le peut aussi ;
- le POC n'a pas de serveur d'application devant l'interface (nginx sert des fichiers statiques).

## Options étudiées

| Critère | A. Jetons en `localStorage` | B. Jetons en mémoire, état du flux en `sessionStorage` | C. *Backend for Frontend* (cookie `HttpOnly`) |
|---|---|---|---|
| Lecture par un script injecté | Oui, à tout moment, y compris par un autre onglet | Seulement pendant que la page tourne, et seulement en appelant le code de la page | Non : le jeton reste côté serveur |
| Persistance après fermeture de l'onglet | Oui, ce qui allonge la fenêtre d'exploitation | Non | Selon le cookie |
| Rechargement de la page | Session conservée | Nouvelle connexion, instantanée grâce à la session SSO de Keycloak | Session conservée |
| Composant supplémentaire | Aucun | Aucun | Un service à écrire, à sécuriser (CSRF) et à exploiter |
| Conformité aux recommandations (OAuth 2.0 for Browser-Based Apps, IETF) | Déconseillé | Admis pour un client public | Recommandé pour les applications sensibles |

## Décision

**Option B.** La bibliothèque `angular-auth-oidc-client` reçoit un stockage maison ([`StockageJetons`](../../frontend/src/app/auth/stockage-jetons.ts)) :

- les jetons et les revendications (`authnResult`, `authzData`, `reusable_refresh_token`, `userData`) restent **en mémoire** ;
- seul l'état non secret du flux (`state`, `nonce`, vérificateur PKCE, indicateur de flux en cours) passe par `sessionStorage`, car il doit survivre à l'aller-retour vers Keycloak ;
- les rôles sont lus dans le **jeton d'identité** (`autoUserInfo: false`), car `userinfo` ne les porte pas ; le realm le garantit par un test (`leJetonDIdentitePorteLesRoles`).

Mesures associées :

- jeton joint aux seuls chemins relatifs `/api/troc` et `/api/notifications`, suivis d'une barre ou de rien ; des tests prouvent qu'il part bien vers `/api/notifications?page=0`, et qu'il ne part ni vers une autre origine, ni vers un chemin voisin (`/api/notifications-pirates`), ni vers Keycloak ;
- CSP stricte servie par nginx : scripts et styles limités à l'origine, avec un nonce par réponse ; `connect-src` limité au realm ;
- rotation des jetons de rafraîchissement à usage unique (realm) et révocation à la déconnexion ;
- adresse de retour validée contre les redirections ouvertes avant la restauration de la page d'origine.

## Conséquences

- ✅ Un script injecté ne trouve aucun jeton dans le stockage du navigateur. La CSP réduit fortement la probabilité d'une injection.
- ✅ Aucun composant serveur supplémentaire pour le POC.
- ⚠️ Un rechargement de la page fait repasser par Keycloak : le retour est automatique si la session SSO est active, mais le membre doit cliquer sur « Se connecter ».
- ⚠️ Un script injecté qui s'exécute *pendant* la session peut toujours appeler l'API au nom du membre. Seule l'option C supprimerait ce risque. Elle est proposée dans le [plan de remédiation](../03-securite/plan-remediation.md) si l'application devait traiter des données plus sensibles.
- Le choix est réversible : passer à C ne change ni le realm (client confidentiel en plus) ni les API.
