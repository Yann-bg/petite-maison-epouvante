package fr.epouvante.troc;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Service troc : annonces d'échange ou de don entre membres, modération automatique
 * et publication de l'événement {@code annonce.publiee}.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class TrocApplication {

    public static void main(String[] args) {
        SpringApplication.run(TrocApplication.class, args);
    }
}
