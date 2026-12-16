package fr.epouvante.troc.annonce.api;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import fr.epouvante.troc.annonce.Annonce;
import fr.epouvante.troc.annonce.AnnonceDejaModereeException;
import fr.epouvante.troc.annonce.AnnonceIntrouvableException;
import fr.epouvante.troc.annonce.AutoModerationException;
import fr.epouvante.troc.annonce.Categorie;
import fr.epouvante.troc.annonce.ContenuAnnonce;
import fr.epouvante.troc.annonce.EtatObjet;
import fr.epouvante.troc.annonce.ServiceAnnonces;
import fr.epouvante.troc.annonce.StatutAnnonce;
import fr.epouvante.troc.annonce.TypeAnnonce;
import fr.epouvante.troc.config.ConfigurationSecurite;

/**
 * Contrat HTTP de la file de modération (US-04) : rôle {@code MODERATEUR} exigé, décisions, validation du
 * motif, erreurs métier (404, 409, 403) au format RFC 9457. Le service métier est simulé.
 */
@WebMvcTest(ModerationController.class)
@Import(ConfigurationSecurite.class)
class ModerationControllerTest {

    private static final String FILE = "/api/troc/moderation/annonces";
    private static final String MODERATEUR = "moderateur-1";
    private static final Instant PROPOSEE_LE = Instant.parse("2026-12-15T10:00:00Z");
    private static final Instant DECISION = Instant.parse("2026-12-16T08:30:00Z");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ServiceAnnonces service;

    @MockitoBean
    private JwtDecoder decodeur;

    /** Un modérateur : Keycloak développe le rôle composite, le jeton porte donc MEMBRE et MODERATEUR. */
    private RequestPostProcessor moderateur() {
        return jeton(MODERATEUR, "MEMBRE", "MODERATEUR");
    }

    private RequestPostProcessor membre() {
        return jeton("membre-2", "MEMBRE");
    }

    /** Jeton porté par l'en-tête {@code Authorization} : la requête traverse toute la chaîne de filtres. */
    private RequestPostProcessor jeton(String sujet, String... roles) {
        Jwt jwt = Jwt.withTokenValue("jeton-" + sujet).header("alg", "RS256")
            .subject(sujet).claim("realm_access", Map.of("roles", List.of(roles))).build();
        when(decodeur.decode(jwt.getTokenValue())).thenReturn(jwt);
        return requete -> {
            requete.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + jwt.getTokenValue());
            return requete;
        };
    }

    private static Annonce aVerifier() {
        return Annonce.proposer("membre-1", new ContenuAnnonce("Figurine contrefaçon Orc",
            "Figurine de 30 cm, boîte d'origine, jamais déballée.", TypeAnnonce.ECHANGE, Categorie.FIGURINES,
            EtatObjet.BON, "un fanzine"), true, PROPOSEE_LE);
    }

    private static MockHttpServletRequestBuilder refuser(UUID id, String corps) {
        return post(FILE + "/" + id + "/refus").contentType(MediaType.APPLICATION_JSON).content(corps);
    }

    // ----- Consultation de la file -----------------------------------------------------------------------

    @Test
    void unModerateurConsulteLaFileSansVoirLAuteur() throws Exception {
        Annonce annonce = aVerifier();
        when(service.fileDeModeration(0, 20)).thenReturn(new PageImpl<>(List.of(annonce), PageRequest.of(0, 20), 1));

        mvc.perform(get(FILE).with(moderateur()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.contenu.length()").value(1))
            .andExpect(jsonPath("$.contenu[0].id").value(annonce.getId().toString()))
            .andExpect(jsonPath("$.contenu[0].titre").value("Figurine contrefaçon Orc"))
            .andExpect(jsonPath("$.contenu[0].description").value("Figurine de 30 cm, boîte d'origine, jamais déballée."))
            .andExpect(jsonPath("$.contenu[0].type").value("ECHANGE"))
            .andExpect(jsonPath("$.contenu[0].categorie").value("FIGURINES"))
            .andExpect(jsonPath("$.contenu[0].etat").value("BON"))
            .andExpect(jsonPath("$.contenu[0].contrepartie").value("un fanzine"))
            .andExpect(jsonPath("$.contenu[0].creeLe").value("2026-12-15T10:00:00Z"))
            .andExpect(jsonPath("$.contenu[0].auteur").doesNotExist())
            .andExpect(content().string(not(containsString("membre-1"))))
            .andExpect(jsonPath("$.page").value(0))
            .andExpect(jsonPath("$.taille").value(20))
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.pages").value(1));
    }

    @Test
    void laFileEstPagineeDansDesLimitesBornees() throws Exception {
        when(service.fileDeModeration(2, 10)).thenReturn(new PageImpl<>(List.of()));

        mvc.perform(get(FILE).param("page", "2").param("taille", "10").with(moderateur())).andExpect(status().isOk());
        verify(service).fileDeModeration(2, 10);

        mvc.perform(get(FILE).param("taille", "500").with(moderateur())).andExpect(status().isBadRequest());
        mvc.perform(get(FILE).param("page", "-1").with(moderateur())).andExpect(status().isBadRequest());
    }

    @Test
    void unMembreSansLeRoleModerateurNeConsultePasLaFile() throws Exception {
        mvc.perform(get(FILE).with(membre())).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void unInternauteNeConsultePasLaFile() throws Exception {
        mvc.perform(get(FILE))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer")));
        verifyNoInteractions(service);
    }

    // ----- Validation ----------------------------------------------------------------------------------

    @Test
    void unModerateurValideUneAnnonce() throws Exception {
        Annonce annonce = aVerifier();
        annonce.valider(MODERATEUR, DECISION);
        when(service.valider(annonce.getId(), MODERATEUR)).thenReturn(annonce);

        mvc.perform(post(FILE + "/" + annonce.getId() + "/validation").with(moderateur()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(annonce.getId().toString()))
            .andExpect(jsonPath("$.statut").value("PUBLIEE"));
    }

    @Test
    void unMembreSansLeRoleModerateurNeDecidePas() throws Exception {
        UUID id = UUID.randomUUID();

        mvc.perform(post(FILE + "/" + id + "/validation").with(membre())).andExpect(status().isForbidden());
        mvc.perform(refuser(id, "{\"motif\":\"objet interdit\"}").with(membre())).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void unInternauteNeDecidePas() throws Exception {
        UUID id = UUID.randomUUID();

        mvc.perform(post(FILE + "/" + id + "/validation"))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer")));
        mvc.perform(refuser(id, "{\"motif\":\"objet interdit\"}")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    // ----- Refus -------------------------------------------------------------------------------------

    @Test
    void unModerateurRefuseUneAnnonceAvecUnMotif() throws Exception {
        Annonce annonce = aVerifier();
        annonce.refuser(MODERATEUR, "objet interdit", DECISION);
        when(service.refuser(annonce.getId(), MODERATEUR, "objet interdit")).thenReturn(annonce);

        mvc.perform(refuser(annonce.getId(), "{\"motif\":\"  objet interdit \"}").with(moderateur()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(annonce.getId().toString()))
            .andExpect(jsonPath("$.statut").value("REFUSEE"));
        verify(service).refuser(annonce.getId(), MODERATEUR, "objet interdit");
    }

    @Test
    void unRefusSansMotifEstRefuseEnIndiquantLeChamp() throws Exception {
        UUID id = UUID.randomUUID();

        mvc.perform(refuser(id, "{}").with(moderateur()))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.champs.motif").value("obligatoire"));
        mvc.perform(refuser(id, "{\"motif\":\"   \"}").with(moderateur()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.champs.motif").value("obligatoire"));
        verify(service, never()).refuser(any(), anyString(), anyString());
    }

    @Test
    void unMotifTropLongEstRefuse() throws Exception {
        mvc.perform(refuser(UUID.randomUUID(), "{\"motif\":\"" + "x".repeat(501) + "\"}").with(moderateur()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.champs.motif").value("500 caractères au plus"));
        verify(service, never()).refuser(any(), anyString(), anyString());
    }

    // ----- Erreurs métier ----------------------------------------------------------------------------

    @Test
    void uneAnnonceInconnueEstIntrouvable() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.valider(id, MODERATEUR)).thenThrow(new AnnonceIntrouvableException(id));

        mvc.perform(post(FILE + "/" + id + "/validation").with(moderateur()))
            .andExpect(status().isNotFound())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("annonce introuvable"));
    }

    @Test
    void uneAnnonceDejaTraiteeEstEnConflit() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.refuser(id, MODERATEUR, "objet interdit"))
            .thenThrow(new AnnonceDejaModereeException(StatutAnnonce.PUBLIEE));

        mvc.perform(refuser(id, "{\"motif\":\"objet interdit\"}").with(moderateur()))
            .andExpect(status().isConflict())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("annonce déjà traitée"))
            .andExpect(jsonPath("$.statut").value("PUBLIEE"));
    }

    @Test
    void deuxDecisionsSimultaneesSontEnConflit() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.valider(id, MODERATEUR)).thenThrow(new ObjectOptimisticLockingFailureException(Annonce.class, id));

        mvc.perform(post(FILE + "/" + id + "/validation").with(moderateur()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.title").value("annonce déjà traitée"))
            .andExpect(jsonPath("$.detail", not(containsString("Annonce"))));
    }

    @Test
    void unModerateurNeTraitePasSaPropreAnnonce() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.valider(id, MODERATEUR)).thenThrow(new AutoModerationException());

        mvc.perform(post(FILE + "/" + id + "/validation").with(moderateur()))
            .andExpect(status().isForbidden())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.title").value("auto-modération interdite"));
    }

    @Test
    void unIdentifiantMalFormeEstRefuse() throws Exception {
        mvc.perform(post(FILE + "/pas-un-uuid/validation").with(moderateur())).andExpect(status().isBadRequest());
        verify(service, never()).valider(any(), anyString());
        verify(service, never()).fileDeModeration(anyInt(), anyInt());
    }
}
