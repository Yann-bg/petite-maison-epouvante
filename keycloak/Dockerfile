# syntax=docker/dockerfile:1
# =============================================================================
# Image Keycloak du cluster : image officielle, optimisée pour le mode production.
#   1. build     : kc.sh build fige les options de construction (base PostgreSQL, sondes, métriques)
#   2. exécution : même image de base, résultat du build copié, démarrage en --optimized
# Pourquoi une image dédiée : l'image officielle, lancée avec ces options, se reconstruit au démarrage
# en écrivant dans /opt/keycloak/lib/quarkus. C'est impossible avec un système de fichiers racine en
# lecture seule (readOnlyRootFilesystem), constaté le 16/12/2026 : « transformed-bytecode.jar:
# Read-only file system ». Optimisée, elle n'écrit plus que dans /tmp et /opt/keycloak/data (volumes).
# Le realm n'est pas dans l'image : il est appliqué par keycloak-config-cli (k8s/app/base/keycloak).
# =============================================================================
FROM quay.io/keycloak/keycloak:26.8.3 AS build

ENV KC_DB=postgres \
    KC_HEALTH_ENABLED=true \
    KC_METRICS_ENABLED=true
RUN /opt/keycloak/bin/kc.sh build

FROM quay.io/keycloak/keycloak:26.8.3

# Fichiers appartenant à root : le processus (UID 1000) ne peut pas modifier le serveur qu'il exécute
COPY --from=build /opt/keycloak/ /opt/keycloak/

USER 1000
EXPOSE 8080 9000
ENTRYPOINT ["/opt/keycloak/bin/kc.sh"]
CMD ["start", "--optimized"]
