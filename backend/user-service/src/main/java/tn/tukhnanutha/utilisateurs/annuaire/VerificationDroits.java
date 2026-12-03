package tn.tukhnanutha.utilisateurs.annuaire;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;

/**
 * Détecte un compte de service sans ses droits (ou avec un secret que Keycloak refuse) AVANT qu'un administrateur ne
 * tombe sur « Chargement… » : au démarrage (journal ERROR qui nomme la cause et le remède) et dans /actuator/health
 * (composant « annuaire », résultat gardé 60 s). Ne fait jamais échouer le démarrage : Keycloak peut démarrer après.
 */
@Component("annuaire")
public class VerificationDroits implements HealthIndicator {

    private static final Logger log = LoggerFactory.getLogger(VerificationDroits.class);
    private static final Duration VALIDITE = Duration.ofSeconds(60);
    public static final String REMEDE = "Rétablir les rôles du compte de service (voir docs/securite.md, « Diagnostic ») : "
            + "infra/keycloak/mettre-a-jour-secrets.sh ou infra/keycloak/ajouter-gestion-utilisateurs.sh.";

    /** Résultat d'une vérification. */
    public record Resultat(boolean ok, Set<String> rolesManquants, String message) {
    }

    private final FournisseurJeton jetons;
    private final Clock horloge;
    private final boolean auDemarrage;
    private Resultat dernier;
    private Instant verifieLe = Instant.MIN;

    @Autowired
    public VerificationDroits(FournisseurJeton jetons, @Value("${annuaire.verification-demarrage:true}") boolean auDemarrage) {
        this(jetons, Clock.systemUTC(), auDemarrage);
    }

    VerificationDroits(FournisseurJeton jetons, Clock horloge, boolean auDemarrage) {
        this.jetons = jetons;
        this.horloge = horloge;
        this.auDemarrage = auDemarrage;
    }

    /** Interroge Keycloak (un jeton) et lit ses rôles ; ne lève jamais d'exception. */
    public synchronized Resultat verifier() {
        try {
            Set<String> manquants = DroitsCompteDeService.manquants(jetons.jeton());
            if (manquants.isEmpty()) {
                dernier = new Resultat(true, Set.of(), "Le compte de service porte les rôles requis");
            } else {
                // Le jeton en cache a été émis sans ces rôles : on l'oublie pour que la correction soit vue tout de suite.
                jetons.invalider();
                dernier = new Resultat(false, manquants, "Le jeton du compte de service gestion-utilisateurs ne porte pas "
                        + "les rôles realm-management " + manquants + " : Keycloak répondra 403 à la page Utilisateurs. " + REMEDE);
            }
        } catch (HttpClientErrorException e) {
            jetons.invalider();
            dernier = new Resultat(false, Set.of(), "Keycloak refuse le jeton du compte de service gestion-utilisateurs ("
                    + e.getStatusCode().value() + ") : le secret GESTION_UTILISATEURS_CLIENT_SECRET diffère de celui du client "
                    + "dans Keycloak. Relancer infra/appliquer-secrets.ps1.");
        } catch (IllegalStateException | IllegalArgumentException | RestClientException e) {
            dernier = new Resultat(false, Set.of(), "Vérification impossible : " + e.getMessage());
        }
        verifieLe = horloge.instant();
        return dernier;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void auDemarrage() {
        if (!auDemarrage) {
            return;
        }
        Resultat r = verifier();
        if (r.ok()) {
            log.info("{}", r.message());
        } else if (r.message().startsWith("Vérification impossible")) {
            log.warn("{} (Keycloak démarre-t-il encore ?)", r.message());
        } else {
            log.error("{}", r.message());
        }
    }

    @Override
    public synchronized Health health() {
        if (dernier == null || horloge.instant().isAfter(verifieLe.plus(VALIDITE))) {
            verifier();
        }
        return dernier.ok() ? Health.up().build()
                : Health.down().withDetail("cause", dernier.message()).build();
    }
}
