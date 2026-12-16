package fr.epouvante.troc.support;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

/** Client HTTP des tests : appelle l'API comme le frontend, sans lever d'exception sur 4xx / 5xx. */
public final class ClientApi {

    private final RestClient client;

    public ClientApi(int port) {
        this.client = RestClient.builder()
            .baseUrl("http://localhost:" + port)
            .defaultStatusHandler(statut -> true, (requete, reponse) -> { })
            .build();
    }

    public ResponseEntity<String> get(String chemin) {
        return client.get().uri(chemin).retrieve().toEntity(String.class);
    }

    public ResponseEntity<String> post(String chemin, String corps, String jeton) {
        return client.post().uri(chemin)
            .contentType(MediaType.APPLICATION_JSON)
            .headers(enTetes -> {
                if (jeton != null) {
                    enTetes.set(HttpHeaders.AUTHORIZATION, "Bearer " + jeton);
                }
            })
            .body(corps)
            .retrieve()
            .toEntity(String.class);
    }
}
