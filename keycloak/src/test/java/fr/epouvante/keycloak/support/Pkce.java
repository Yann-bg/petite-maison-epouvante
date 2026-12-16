package fr.epouvante.keycloak.support;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Paire PKCE (RFC 7636), calculée comme le fera l'interface Angular : un vérificateur aléatoire gardé par le
 * navigateur, et son empreinte SHA-256 (méthode {@code S256}) envoyée avec la demande d'autorisation.
 */
public final class Pkce {

    private static final SecureRandom ALEA = new SecureRandom();
    private static final Base64.Encoder BASE64_URL = Base64.getUrlEncoder().withoutPadding();

    private Pkce() {
    }

    /** @return 43 caractères base64url (32 octets aléatoires), longueur minimale de la RFC 7636 */
    public static String verificateur() {
        byte[] octets = new byte[32];
        ALEA.nextBytes(octets);
        return BASE64_URL.encodeToString(octets);
    }

    /** @return {@code BASE64URL(SHA-256(verificateur))} */
    public static String defi(String verificateur) {
        try {
            byte[] empreinte = MessageDigest.getInstance("SHA-256")
                .digest(verificateur.getBytes(StandardCharsets.US_ASCII));
            return BASE64_URL.encodeToString(empreinte);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 est fourni par toute JVM", e);
        }
    }
}
