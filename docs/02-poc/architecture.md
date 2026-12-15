# Architecture technique

> À rédiger. Le schéma (fait maison) doit montrer **les technologies retenues** (frameworks, bases de données, protocoles) **et la sécurité** (TLS, OIDC/JWT, NetworkPolicies, secrets).

## Composants

| Composant | Responsabilité | Technologie | Sécurité |
|---|---|---|---|
| Ingress | Point d'entrée unique, terminaison TLS, rate limiting | Traefik + cert-manager | HTTPS, en-têtes de sécurité |
| frontend | Interface accessible et internationalisée | Angular | OIDC Authorization Code + PKCE |
| troc | Annonces, modération | Spring Boot, PostgreSQL | Resource Server JWT, rôles |
| notification | Centres d'intérêt, notifications | Spring Boot, PostgreSQL | Resource Server JWT |
| broker | Événements « annonce publiée » | *choix issu de l'expérimentation 01* | Authentification, ACL |
| Keycloak | Identités, rôles | Keycloak | OIDC, MFA possible |
| Observabilité | Métriques, traces | Prometheus, Grafana, OpenTelemetry, Tempo | — |

## Protocoles

*À compléter : HTTPS/REST (front → API), JWT (OAuth 2.0 / OIDC), AMQP ou protocole Kafka (événements), OTLP (traces).*
