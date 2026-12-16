package fr.epouvante.notification.notification.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import fr.epouvante.notification.config.ConfigurationSecurite;
import fr.epouvante.notification.notification.Notification;
import fr.epouvante.notification.notification.Notifications;
import fr.epouvante.notification.notification.PageNotifications;

/** Contrat HTTP de US-07 : liste paginée, marquage comme lue, confidentialité des notifications. */
@WebMvcTest(NotificationController.class)
@Import({ConfigurationSecurite.class, NotificationControllerTest.Horloge.class})
class NotificationControllerTest {

    private static final Instant MAINTENANT = Instant.parse("2026-12-16T09:00:00Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class Horloge {
        @Bean
        Clock horloge() {
            return Clock.fixed(MAINTENANT, ZoneOffset.UTC);
        }
    }

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private Notifications notifications;

    @MockitoBean
    private JwtDecoder decodeur;

    private RequestPostProcessor jeton(String sujet, String... roles) {
        Jwt jwt = Jwt.withTokenValue("jeton-" + sujet).header("alg", "RS256")
            .subject(sujet).claim("realm_access", Map.of("roles", List.of(roles))).build();
        when(decodeur.decode(jwt.getTokenValue())).thenReturn(jwt);
        return requete -> {
            requete.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + jwt.getTokenValue());
            return requete;
        };
    }

    @Test
    void unMembreConsulteSesNotifications() throws Exception {
        UUID id = UUID.randomUUID();
        when(notifications.lister("alice", 0, 20)).thenReturn(new PageNotifications(List.of(new Notification(id,
            UUID.randomUUID(), "Figurine Orc édition festival", "FIGURINES", MAINTENANT, false)), 0, 20, 1, 1, 1));

        mvc.perform(get("/api/notifications").with(jeton("alice", "MEMBRE")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.contenu[0].id").value(id.toString()))
            .andExpect(jsonPath("$.contenu[0].titre").value("Figurine Orc édition festival"))
            .andExpect(jsonPath("$.contenu[0].lue").value(false))
            .andExpect(jsonPath("$.nonLues").value(1))
            .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void laPaginationEstBornee() throws Exception {
        mvc.perform(get("/api/notifications?taille=51").with(jeton("alice", "MEMBRE")))
            .andExpect(status().isBadRequest());
        mvc.perform(get("/api/notifications?page=-1").with(jeton("alice", "MEMBRE")))
            .andExpect(status().isBadRequest());

        verify(notifications, never()).lister(anyString(), anyInt(), anyInt());
    }

    @Test
    void unMembreMarqueUneNotificationCommeLue() throws Exception {
        UUID id = UUID.randomUUID();
        when(notifications.marquerLue(id, "alice", MAINTENANT)).thenReturn(true);

        mvc.perform(put("/api/notifications/{id}/lue", id).with(jeton("alice", "MEMBRE")))
            .andExpect(status().isNoContent());
    }

    @Test
    void laNotificationDUnAutreMembreEstIntrouvable() throws Exception {
        UUID id = UUID.randomUUID();
        when(notifications.marquerLue(id, "bruno", MAINTENANT)).thenReturn(false);

        mvc.perform(put("/api/notifications/{id}/lue", id).with(jeton("bruno", "MEMBRE")))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.title").value("notification introuvable"));
    }

    @Test
    void unIdentifiantMalFormeEstRefuse() throws Exception {
        mvc.perform(put("/api/notifications/{id}/lue", "pas-un-uuid").with(jeton("alice", "MEMBRE")))
            .andExpect(status().isBadRequest());

        verify(notifications, never()).marquerLue(any(), anyString(), any());
    }

    @Test
    void unInternauteEstRefuse() throws Exception {
        mvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/notifications/{id}/lue", UUID.randomUUID())).andExpect(status().isUnauthorized());
    }

    @Test
    void unUtilisateurSansLeRoleMembreEstInterdit() throws Exception {
        mvc.perform(put("/api/notifications/{id}/lue", UUID.randomUUID()).with(jeton("x", "AUTRE")))
            .andExpect(status().isForbidden());

        verify(notifications, never()).marquerLue(any(), eq("x"), any());
    }
}
