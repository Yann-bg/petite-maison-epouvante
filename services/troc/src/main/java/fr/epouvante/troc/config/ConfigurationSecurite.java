package fr.epouvante.troc.config;

import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import fr.epouvante.troc.securite.ConvertisseurRolesKeycloak;

/**
 * Le service est un <i>resource server</i> OAuth 2.0 : il ne gère ni comptes ni sessions. Chaque requête
 * protégée porte un jeton d'accès Keycloak (JWT), vérifié localement : signature (clés publiques JWKS du
 * realm), émetteur, audience {@code troc}, expiration. Voir {@code application.yaml}.
 *
 * <p>Refus par défaut : toute route non listée ici est interdite.
 */
@Configuration(proxyBeanMethods = false)
public class ConfigurationSecurite {

    @Bean
    SecurityFilterChain securite(HttpSecurity http) throws Exception {
        JwtAuthenticationConverter roles = new JwtAuthenticationConverter();
        roles.setJwtGrantedAuthoritiesConverter(new ConvertisseurRolesKeycloak());

        return http
            .authorizeHttpRequests(acces -> acces
                // Sondes Kubernetes et métriques : port de gestion séparé, filtré par NetworkPolicy
                .requestMatchers(EndpointRequest.to("health", "info", "prometheus")).permitAll()
                // US-01 : consultation publique, sans compte
                .requestMatchers(HttpMethod.GET, "/api/troc/annonces", "/api/troc/annonces/*").permitAll()
                // US-02 : publication réservée aux membres
                .requestMatchers(HttpMethod.POST, "/api/troc/annonces").hasRole("MEMBRE")
                // Réponses d'erreur générées par Spring (400, 404...) après le contrôle d'accès
                .requestMatchers("/error").permitAll()
                .anyRequest().denyAll())
            .oauth2ResourceServer(serveur -> serveur.jwt(jwt -> jwt.jwtAuthenticationConverter(roles)))
            // API sans état : aucune session, donc aucun cookie de session à protéger
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            // CSRF désactivé, choix revu (hotspot Sonar S4502) : une attaque CSRF exploite un identifiant que le
            // navigateur joint de lui-même (cookie). Ici l'identité n'est portée que par l'en-tête Authorization,
            // qu'un site tiers ne peut pas ajouter. Laissé actif, le filtre répondrait 403 au lieu de 401 à un
            // internaute non authentifié, contrairement au critère d'acceptation de US-02.
            .csrf(csrf -> csrf.disable())
            .headers(Customizer.withDefaults())
            .build();
    }
}
