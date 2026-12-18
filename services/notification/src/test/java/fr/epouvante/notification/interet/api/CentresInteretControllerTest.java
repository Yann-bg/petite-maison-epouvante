package fr.epouvante.notification.interet.api;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import fr.epouvante.notification.config.ConfigurationSecurite;
import fr.epouvante.notification.interet.Categorie;
import fr.epouvante.notification.interet.CentresInteret;

/** Contrat HTTP de US-05 : contrôle d'accès, validation de la liste fermée des catégories. */
@WebMvcTest(CentresInteretController.class)
@Import(ConfigurationSecurite.class)
class CentresInteretControllerTest {

    private static final String CHEMIN = "/api/notifications/centres-interet";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private CentresInteret centresInteret;

    @MockitoBean
    private JwtDecoder decodeur;

    /** Jeton porté par l'en-tête Authorization : toute la chaîne de filtres est traversée. */
    private RequestPostProcessor jeton(String sujet, String... roles) {
        Jwt jwt = Jwt.withTokenValue("jeton-" + sujet).header("alg", "RS256")
            .subject(sujet).claim("realm_access", Map.of("roles", List.of(roles))).build();
        when(decodeur.decode(jwt.getTokenValue())).thenReturn(jwt);
        return requete -> {
            requete.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + jwt.getTokenValue());
            return requete;
        };
    }

    private static MockHttpServletRequestBuilder choisir(String corps) {
        return put(CHEMIN).contentType(MediaType.APPLICATION_JSON).content(corps);
    }

    @Test
    void unMembreLitSesCentresInteret() throws Exception {
        when(centresInteret.lire("alice")).thenReturn(EnumSet.of(Categorie.FILMS, Categorie.FIGURINES));

        mvc.perform(get(CHEMIN).with(jeton("alice", "MEMBRE")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.categories").value(contains("FIGURINES", "FILMS")));
    }

    @Test
    void unMembreRemplaceSesCentresInteret() throws Exception {
        mvc.perform(choisir("{\"categories\":[\"FILMS\",\"FIGURINES\",\"FILMS\"]}").with(jeton("alice", "MEMBRE")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.categories").value(contains("FIGURINES", "FILMS")));

        verify(centresInteret).remplacer("alice", EnumSet.of(Categorie.FIGURINES, Categorie.FILMS));
    }

    @Test
    void uneListeVideRetireTousLesCentresInteret() throws Exception {
        mvc.perform(choisir("{\"categories\":[]}").with(jeton("alice", "MEMBRE")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.categories").isEmpty());

        verify(centresInteret).remplacer("alice", Set.of());
    }

    @Test
    void uneCategorieInconnueEstRefuseeEnIndiquantLeChamp() throws Exception {
        mvc.perform(choisir("{\"categories\":[\"FILMS\",\"CUISINE\"]}").with(jeton("alice", "MEMBRE")))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.champs.categories").value("valeur non reconnue"));

        verify(centresInteret, never()).remplacer(anyString(), any());
    }

    @Test
    void laListeEstObligatoire() throws Exception {
        mvc.perform(choisir("{}").with(jeton("alice", "MEMBRE")))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.champs.categories").value("obligatoire"));
    }

    @Test
    void uneCategorieNulleEstRefusee() throws Exception {
        mvc.perform(choisir("{\"categories\":[null]}").with(jeton("alice", "MEMBRE")))
            .andExpect(status().isBadRequest());

        verify(centresInteret, never()).remplacer(anyString(), any());
    }

    @Test
    void unInternauteEstRefuse() throws Exception {
        mvc.perform(get(CHEMIN))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer")));
        mvc.perform(choisir("{\"categories\":[]}"))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer")));
    }

    @Test
    void unUtilisateurSansLeRoleMembreEstInterdit() throws Exception {
        mvc.perform(get(CHEMIN).with(jeton("x", "AUTRE"))).andExpect(status().isForbidden());
    }
}
