# syntax=docker/dockerfile:1
# =============================================================================
# Image du service notification : construction en deux étapes.
#   1. build   : JDK + Maven (wrapper), produit le jar puis l'éclate en couches
#   2. exécution : JRE seul, utilisateur non root, aucun outil de compilation
# Les couches (dépendances, puis code) changent rarement ensemble : une modification
# du code ne réécrit que la dernière couche, l'image se pousse et se tire plus vite.
# Les tests ne sont pas lancés ici : ils ont déjà été exécutés par la CI (ci-java.yml).
# =============================================================================
FROM eclipse-temurin:25.0.5.1_2-jdk-alpine AS build
WORKDIR /build

# Dépendances d'abord : couche mise en cache tant que pom.xml ne change pas
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN ./mvnw -B -q dependency:go-offline

COPY src/ src/
RUN ./mvnw -B -q package -DskipTests \
 && java -Djarmode=tools -jar target/notification-*.jar extract --layers --launcher --destination extrait

FROM eclipse-temurin:25.0.5.1_2-jre-alpine

# Correctifs de sécurité Alpine publiés après l'image de base (Trivy : 0 HIGH/CRITICAL corrigible),
# puis utilisateur sans privilège, UID fixe (cohérent avec runAsUser des manifestes Kubernetes)
RUN apk upgrade --no-cache \
 && addgroup -S -g 10001 notification && adduser -S -u 10001 -G notification -H -s /sbin/nologin notification
WORKDIR /app

COPY --from=build --chown=10001:10001 /build/extrait/dependencies/ ./
COPY --from=build --chown=10001:10001 /build/extrait/spring-boot-loader/ ./
COPY --from=build --chown=10001:10001 /build/extrait/snapshot-dependencies/ ./
COPY --from=build --chown=10001:10001 /build/extrait/application/ ./

USER 10001:10001
EXPOSE 8080 8081

# Pour docker run / compose ; Kubernetes utilise ses propres sondes (liveness, readiness)
HEALTHCHECK --interval=30s --timeout=3s --start-period=60s --retries=3 \
  CMD wget -q -O /dev/null http://127.0.0.1:8081/actuator/health/liveness || exit 1

# Mémoire calée sur la limite du conteneur ; arrêt net en cas d'OutOfMemoryError (Kubernetes redémarre le pod)
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", \
            "org.springframework.boot.loader.launch.JarLauncher"]
