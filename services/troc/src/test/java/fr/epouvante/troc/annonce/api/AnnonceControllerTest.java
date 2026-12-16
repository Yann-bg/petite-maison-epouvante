package fr.epouvante.troc.annonce.api;

import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import fr.epouvante.troc.annonce.Annonce;
import fr.epouvante.troc.annonce.Categorie;
import fr.epouvante.troc.annonce.ContenuAnnonce;
import fr.epouvante.troc.annonce.CoordonneesInterditesException;
import fr.epouvante.troc.annonce.EtatObjet;
import fr.epouvante.troc.annonce.ServiceAnnonces;
import fr.epouvante.troc.annonce.TypeAnnonce;
import fr.epouvante.troc.config.ConfigurationSecurite;

/**
 * Contrat HTTP de l'API : codes de réponse, contrôle d'accès (401 / 403), validation des entrées
 * et format des erreurs (RFC 9457). Le service métier est simulé : seule la couche web est testée ici.
 */
@WebMvcTest(AnnonceController.class)
@Import(ConfigurationSecurite.class)
class AnnonceControllerTest {

    private static final String ANNONCES = "/api/troc/annonces";
    private static final String CONFORME = """
        {"titre":"Figurine Orc édition festival","description":"Figurine de 30 cm, boîte d'origine, jamais déballée.",
         "type":"DON","categorie":"FIGURINES","etat":"NEUF"}
        """;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ServiceAnnonces service;

    @MockitoBean
    private JwtDecoder decodeur;

    private RequestPostProcessor membre() {
        return jeton("MEMBRE");
    }

    /**
     * Jeton porté par l'en-tête {@code Authorization}, comme en production : la requête traverse toute la
     * chaîne de filtres (extraction du jeton, exemption CSRF des requêtes Bearer, conversion des rôles).
     * Seule la vérification cryptographique est simulée ; elle est couverte par {@code SecuriteApiIT}.
     */
    private RequestPostProcessor jeton(String... roles) {
        Jwt jwt = Jwt.withTokenValue("jeton-" + String.join("-", roles)).header("alg", "RS256")
            .subject("membre-1").claim("realm_access", Map.of("roles", List.of(roles))).build();
        when(decodeur.decode(jwt.getTokenValue())).thenReturn(jwt);
        return requete -> {
            requete.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + jwt.getTokenValue());
            return requete;
        };
    }

    private static MockHttpServletRequestBuilder proposer(String corps) {
        return post(ANNONCES).contentType(MediaType.APPLICATION_JSON).content(corps);
    }

    private static Annonce annonce(boolean aVerifier) {
        return Annonce.proposer("membre-1", new ContenuAnnonce("Figurine Orc édition festival",
            "Figurine de 30 cm, boîte d'origine, jamais déballée.", TypeAnnonce.DON, Categorie.FIGURINES, EtatObjet.NEUF,
            null), aVerifier, Instant.parse("2026-12-15T10:00:00Z"));
    }

    // ----- US-01 : consultation publique -------------------------------------------------------------

    @Test
    void unInternauteConsulteLesAnnoncesSansVoirLeurAuteur() throws Exception {
        Annonce publiee = annonce(false);
        when(service.consulter(Optional.empty(), 0, 20)).thenReturn(new PageImpl<>(List.of(publiee), PageRequest.of(0, 20), 1));

        mvc.perform(get(ANNONCES))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.contenu.length()").value(1))
            .andExpect(jsonPath("$.contenu[0].id").value(publiee.getId().toString()))
            .andExpect(jsonPath("$.contenu[0].titre").value("Figurine Orc édition festival"))
            .andExpect(jsonPath("$.contenu[0].categorie").value("FIGURINES"))
            .andExpect(jsonPath("$.contenu[0].publieeLe").value("2026-12-15T10:00:00Z"))
            .andExpect(jsonPath("$.contenu[0].auteur").doesNotExist())
            .andExpect(content().string(not(containsString("membre-1"))))
            .andExpect(jsonPath("$.page").value(0))
            .andExpect(jsonPath("$.taille").value(20))
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.pages").value(1));
    }

    @Test
    void unInternauteFiltreParCategorieEtPagine() throws Exception {
        when(service.consulter(Optional.of(Categorie.FILMS), 2, 10)).thenReturn(new PageImpl<>(List.of()));

        mvc.perform(get(ANNONCES).param("categorie", "FILMS").param("page", "2").param("taille", "10"))
            .andExpect(status().isOk());
        verify(service).consulter(Optional.of(Categorie.FILMS), 2, 10);
    }

    @Test
    void uneCategorieInconnueEstRefusee() throws Exception {
        mvc.perform(get(ANNONCES).param("categorie", "CUISINE"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void uneTailleDePageExcessiveEstRefusee() throws Exception {
        mvc.perform(get(ANNONCES).param("taille", "500")).andExpect(status().isBadRequest());
        mvc.perform(get(ANNONCES).param("page", "-1")).andExpect(status().isBadRequest());
    }

    @Test
    void unInternauteConsulteUneAnnoncePubliee() throws Exception {
        Annonce publiee = annonce(false);
        when(service.publiee(publiee.getId())).thenReturn(Optional.of(publiee));

        mvc.perform(get(ANNONCES + "/" + publiee.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.titre").value("Figurine Orc édition festival"))
            .andExpect(jsonPath("$.auteur").doesNotExist());
    }

    @Test
    void uneAnnonceNonPublieeEstIntrouvable() throws Exception {
        when(service.publiee(any())).thenReturn(Optional.empty());

        mvc.perform(get(ANNONCES + "/" + UUID.randomUUID())).andExpect(status().isNotFound());
    }

    // ----- US-02 : publication ------------------------------------------------------------------------

    @Test
    void unMembrePublieUneAnnonceConforme() throws Exception {
        Annonce creee = annonce(false);
        when(service.proposer(eq("membre-1"), any())).thenReturn(creee);

        mvc.perform(proposer(CONFORME).with(membre()))
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", endsWith(ANNONCES + "/" + creee.getId())))
            .andExpect(jsonPath("$.id").value(creee.getId().toString()))
            .andExpect(jsonPath("$.statut").value("PUBLIEE"));
        verify(service).proposer("membre-1", new ContenuAnnonce("Figurine Orc édition festival",
            "Figurine de 30 cm, boîte d'origine, jamais déballée.", TypeAnnonce.DON, Categorie.FIGURINES, EtatObjet.NEUF,
            null));
    }

    @Test
    void uneAnnonceSignaleeEstCreeeEnAttenteDeModeration() throws Exception {
        when(service.proposer(eq("membre-1"), any())).thenReturn(annonce(true));

        mvc.perform(proposer(CONFORME).with(membre()))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.statut").value("A_VERIFIER"));
    }

    @Test
    void unInternauteNePeutPasPublier() throws Exception {
        mvc.perform(proposer(CONFORME))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer")));
        verify(service, never()).proposer(any(), any());
    }

    @Test
    void unUtilisateurSansLeRoleMembreNePeutPasPublier() throws Exception {
        mvc.perform(proposer(CONFORME).with(jeton("AUTRE"))).andExpect(status().isForbidden());
        verify(service, never()).proposer(any(), any());
    }

    @Test
    void lesCoordonneesSontRefuseesAvecLeMotifEtLesChamps() throws Exception {
        when(service.proposer(eq("membre-1"), any())).thenThrow(new CoordonneesInterditesException(List.of("description")));

        mvc.perform(proposer(CONFORME).with(membre()))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("coordonnées interdites"))
            .andExpect(jsonPath("$.champs[0]").value("description"));
    }

    @Test
    void uneAnnonceSansCategorieEstRefuseeEnIndiquantLeChamp() throws Exception {
        mvc.perform(proposer(CONFORME.replace("\"categorie\":\"FIGURINES\",", "")).with(membre()))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("requête invalide"))
            .andExpect(jsonPath("$.champs.categorie").value("obligatoire"));
        verify(service, never()).proposer(any(), any());
    }

    @Test
    void lesLongueursDuTitreEtDeLaDescriptionSontControlees() throws Exception {
        mvc.perform(proposer(CONFORME.replace("Figurine Orc édition festival", "Orc")
                .replace("Figurine de 30 cm, boîte d'origine, jamais déballée.", "Trop court")).with(membre()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.champs.titre").value("entre 5 et 80 caractères"))
            .andExpect(jsonPath("$.champs.description").value("entre 20 et 2000 caractères"));
    }

    @Test
    void uneCategorieInconnueEstRefuseeEnIndiquantLeChamp() throws Exception {
        mvc.perform(proposer(CONFORME.replace("FIGURINES", "CUISINE")).with(membre()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.champs.categorie").value("valeur non reconnue"));
    }

    @Test
    void unDonNePrecisePasDeContrepartie() throws Exception {
        mvc.perform(proposer(CONFORME.replace("\"etat\":\"NEUF\"", "\"etat\":\"NEUF\",\"contrepartie\":\"un fanzine\""))
                .with(membre()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.champs.contrepartie").value("réservée aux échanges"));
    }

    @Test
    void unEchangePrecisantSaContrepartieEstAccepte() throws Exception {
        when(service.proposer(eq("membre-1"), any())).thenReturn(annonce(false));

        mvc.perform(proposer(CONFORME.replace("DON", "ECHANGE")
                .replace("\"etat\":\"NEUF\"", "\"etat\":\"NEUF\",\"contrepartie\":\"un fanzine\"")).with(membre()))
            .andExpect(status().isCreated());
    }

    @Test
    void unCorpsIllisibleEstRefuse() throws Exception {
        mvc.perform(proposer("{pas du json").with(membre()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.title").value("requête invalide"))
            .andExpect(jsonPath("$.champs").doesNotExist());
    }
}
