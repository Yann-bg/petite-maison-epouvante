package fr.epouvante.troc.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;

/**
 * Joue le rôle de Keycloak dans les tests : émet des jetons au format Keycloak, signés par une paire de clés
 * RSA générée à chaque exécution (aucune clé privée versionnée), et publie la clé publique sur un point
 * JWKS local. Le service vérifie donc ces jetons <b>exactement comme en production</b> : téléchargement des
 * clés JWKS, signature, émetteur, audience, expiration.
 */
public final class JetonsSignes {

    public static final String EMETTEUR = "https://auth.test/realms/epouvante";

    private static final KeyPair CLES = genererCles();
    private static final KeyPair AUTRES_CLES = genererCles();
    private static final HttpServer SERVEUR_JWKS = demarrerServeurJwks();

    private JetonsSignes() {
    }

    /** @return l'adresse du point JWKS, pour {@code spring.security.oauth2.resourceserver.jwt.jwk-set-uri} */
    public static String adresseJwks() {
        return "http://localhost:" + SERVEUR_JWKS.getAddress().getPort() + "/certs";
    }

    public static String membre(String sujet) {
        return jeton().sujet(sujet).roles("MEMBRE").creer();
    }

    /**
     * Jeton d'un modérateur tel que Keycloak l'émet : {@code MODERATEUR} est composite de {@code MEMBRE},
     * et Keycloak place les deux rôles dans {@code realm_access.roles} (vérifié par les tests du realm).
     */
    public static String moderateur(String sujet) {
        return jeton().sujet(sujet).roles("MEMBRE", "MODERATEUR").creer();
    }

    public static Constructeur jeton() {
        return new Constructeur();
    }

    /** Jeton modifiable champ par champ, pour tester chaque cause de refus. */
    public static final class Constructeur {

        private String sujet = "membre-" + UUID.randomUUID();
        private List<String> roles = List.of();
        private String audience = "troc";
        private String emetteur = EMETTEUR;
        private Duration validite = Duration.ofMinutes(5);
        private KeyPair cles = CLES;

        public Constructeur sujet(String valeur) {
            this.sujet = valeur;
            return this;
        }

        public Constructeur roles(String... valeurs) {
            this.roles = List.of(valeurs);
            return this;
        }

        public Constructeur audience(String valeur) {
            this.audience = valeur;
            return this;
        }

        public Constructeur emetteur(String valeur) {
            this.emetteur = valeur;
            return this;
        }

        /** Une durée négative produit un jeton déjà expiré. */
        public Constructeur validite(Duration valeur) {
            this.validite = valeur;
            return this;
        }

        public Constructeur signeParUneAutreCle() {
            this.cles = AUTRES_CLES;
            return this;
        }

        public String creer() {
            Instant maintenant = Instant.now();
            Instant expiration = maintenant.plus(validite);
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(sujet)
                .issuer(emetteur)
                .audience(audience)
                .issueTime(Date.from(validite.isNegative() ? expiration.minusSeconds(60) : maintenant))
                .expirationTime(Date.from(expiration))
                .claim("realm_access", Map.of("roles", roles))
                .claim("azp", "frontend")
                .build();
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test").build(), claims);
            try {
                jwt.sign(new RSASSASigner((RSAPrivateKey) cles.getPrivate()));
            } catch (JOSEException e) {
                throw new IllegalStateException(e);
            }
            return jwt.serialize();
        }
    }

    private static KeyPair genererCles() {
        try {
            KeyPairGenerator generateur = KeyPairGenerator.getInstance("RSA");
            generateur.initialize(2048);
            return generateur.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Point JWKS minimal, au format de Keycloak ({@code /protocol/openid-connect/certs}). */
    private static HttpServer demarrerServeurJwks() {
        RSAKey cle = new RSAKey.Builder((RSAPublicKey) CLES.getPublic()).keyID("test").algorithm(JWSAlgorithm.RS256).build();
        byte[] jwks = new JWKSet(cle).toString().getBytes(StandardCharsets.UTF_8);
        try {
            HttpServer serveur = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            serveur.createContext("/certs", echange -> {
                echange.getResponseHeaders().set("Content-Type", "application/json");
                echange.sendResponseHeaders(200, jwks.length);
                try (var corps = echange.getResponseBody()) {
                    corps.write(jwks);
                }
            });
            serveur.start();
            return serveur;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
