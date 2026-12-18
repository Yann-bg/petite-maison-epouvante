package fr.epouvante.troc.config;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.DelegatingAccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;

import fr.epouvante.troc.securite.ConvertisseurRolesKeycloak;

/**
 * Le service est un <i>resource server</i> OAuth 2.0 : il ne gère ni comptes ni sessions. Chaque requête
 * protégée porte un jeton d'accès Keycloak (JWT), vérifié localement : signature (clés publiques JWKS du
 * realm), émetteur, audience {@code troc}, expiration. Voir {@code application.yaml}.
 *
 * <p>Refus par défaut : toute route non listée ici est interdite.
 *
 * <p>Protection CSRF laissée active (défense en profondeur). Spring Security en exempte d'office les requêtes
 * qui portent un en-tête {@code Authorization: Bearer} : un site tiers ne peut pas forger cet en-tête, et
 * l'API n'utilise aucun cookie. Une requête d'écriture refusée par le filtre CSRF est donc une requête
 * <em>sans jeton</em> : elle n'a présenté aucune identité et reçoit 401 avec {@code WWW-Authenticate: Bearer}
 * (critère de US-02), au lieu du 403 générique du filtre.
 */
@Configuration(proxyBeanMethods = false)
public class ConfigurationSecurite {

    @Bean
    SecurityFilterChain securite(HttpSecurity http) throws Exception {
        JwtAuthenticationConverter roles = new JwtAuthenticationConverter();
        roles.setJwtGrantedAuthoritiesConverter(new ConvertisseurRolesKeycloak());

        BearerTokenAuthenticationEntryPoint authentificationRequise = new BearerTokenAuthenticationEntryPoint();
        AccessDeniedHandler refus = new DelegatingAccessDeniedHandler(
            new LinkedHashMap<>(Map.of(CsrfException.class, (requete, reponse, refusCsrf) ->
                authentificationRequise.commence(requete, reponse,
                    new InsufficientAuthenticationException("jeton d'accès requis", refusCsrf)))),
            new BearerTokenAccessDeniedHandler());

        return http
            .authorizeHttpRequests(acces -> acces
                // Sondes Kubernetes et métriques : port de gestion séparé, filtré par NetworkPolicy
                .requestMatchers(EndpointRequest.to("health", "info", "prometheus")).permitAll()
                // US-01 : consultation publique, sans compte
                .requestMatchers(HttpMethod.GET, "/api/troc/annonces", "/api/troc/annonces/*").permitAll()
                // US-02 : publication réservée aux membres
                .requestMatchers(HttpMethod.POST, "/api/troc/annonces").hasRole("MEMBRE")
                // US-04 : file de modération et décisions réservées aux modérateurs
                .requestMatchers(HttpMethod.GET, "/api/troc/moderation/annonces").hasRole("MODERATEUR")
                .requestMatchers(HttpMethod.POST, "/api/troc/moderation/annonces/*/validation",
                    "/api/troc/moderation/annonces/*/refus").hasRole("MODERATEUR")
                // Réponses d'erreur générées par Spring (400, 404...) après le contrôle d'accès
                .requestMatchers("/error").permitAll()
                .anyRequest().denyAll())
            .oauth2ResourceServer(serveur -> serveur.jwt(jwt -> jwt.jwtAuthenticationConverter(roles)))
            // API sans état : aucune session, donc aucun cookie de session à protéger
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            // Gestionnaire unique : utilisé par le filtre CSRF et par le contrôle d'accès (403 si rôle absent)
            .exceptionHandling(erreurs -> erreurs.accessDeniedHandler(refus))
            .headers(Customizer.withDefaults())
            .build();
    }
}
