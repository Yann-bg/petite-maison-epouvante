# syntax=docker/dockerfile:1
# =============================================================================
# Image du frontend : construction en deux étapes.
#   1. build     : Node, installation stricte (npm ci) et build de production
#   2. exécution : nginx non root (UID 101), fichiers statiques seulement, aucun Node
# Les tests ne sont pas lancés ici : ils ont déjà été exécutés par la CI (ci-frontend.yml).
# Variables d'exécution obligatoires : KEYCLOAK_EMETTEUR (URL du realm), KEYCLOAK_CLIENT.
# =============================================================================
FROM node:26-alpine3.24 AS build
WORKDIR /build

# Dépendances d'abord : couche mise en cache tant que le lockfile ne change pas
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund

COPY angular.json tsconfig.json tsconfig.app.json ./
COPY public/ public/
COPY src/ src/
RUN npx ng build \
 && rm dist/frontend/browser/config.json

FROM nginxinc/nginx-unprivileged:1.31.7-alpine3.24

# Correctifs de sécurité Alpine publiés après l'image de base (Trivy : 0 HIGH/CRITICAL corrigible)
USER root
RUN apk upgrade --no-cache
USER 101

COPY --chown=101:101 nginx/entetes-securite.conf /etc/nginx/entetes-securite.conf
COPY --chown=101:101 nginx/default.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build --chown=101:101 /build/dist/frontend/browser/ /usr/share/nginx/html/

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=3s --start-period=5s --retries=3 \
  CMD wget -q -O /dev/null http://127.0.0.1:8080/sante || exit 1
