package tn.tukhnanutha.campagnes.diffusion;

import org.springframework.stereotype.Component;
import tn.tukhnanutha.campagnes.CampagnesProperties;
import tn.tukhnanutha.campagnes.domaine.HorlogeSimulee;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;

/**
 * Heure qui pilote les créneaux : SIMULEE (heure des mesures du simulateur, extrapolée entre deux mesures) ou REELLE
 * (heure locale du fuseau configuré, via l'horloge injectée). Le reste du service ne connaît que cette classe.
 */
@Component
public class HorlogeDiffusion {

    private final boolean simulee;
    private volatile HorlogeSimulee horlogeSimulee = nouvelle();
    private final Clock horloge;
    private final ZoneId fuseau;

    public HorlogeDiffusion(CampagnesProperties proprietes, Clock horloge) {
        this.simulee = !"REELLE".equalsIgnoreCase(proprietes.sourceHeure());
        this.horloge = horloge;
        this.fuseau = ZoneId.of(proprietes.fuseau());
    }

    private static HorlogeSimulee nouvelle() {
        return new HorlogeSimulee(288, Duration.ofSeconds(60));
    }

    /** Oublie l'heure simulée connue (tests). */
    public void reinitialiser() {
        horlogeSimulee = nouvelle();
    }

    /** Une mesure annonce l'heure simulée « HH:mm » ; sans effet en mode REELLE ou si le format est illisible. */
    public void observerMesure(String heureSimulee, Instant recueA) {
        if (!simulee || heureSimulee == null || recueA == null) {
            return;
        }
        try {
            horlogeSimulee.observer(LocalTime.parse(heureSimulee), recueA);
        } catch (java.time.format.DateTimeParseException e) {
            // mesure sans heure exploitable : ignorée
        }
    }

    /** Heure de diffusion à {@code maintenant}, vide si le simulateur est muet (diffusion suspendue). */
    public Optional<LocalTime> heureA(Instant maintenant) {
        return simulee ? horlogeSimulee.heureA(maintenant)
                : Optional.of(maintenant.atZone(fuseau).toLocalTime());
    }

    /** Secondes de diffusion écoulées entre deux instants réels. */
    public double secondesEcoulees(Instant de, Instant a) {
        if (simulee) {
            return horlogeSimulee.secondesSimulees(de, a);
        }
        return a.isAfter(de) ? Duration.between(de, a).toMillis() / 1000.0 : 0;
    }

    /**
     * Durée de diffusion qui s'écoule pendant {@code reel} secondes réelles à partir de {@code maintenant} : 15 s réelles
     * valent 72 min simulées à 288×, 15 s en heure réelle. Sert à anticiper l'envoi d'une commande de la latence de
     * bout en bout (réconciliation, commande, MQTT, exécution, mesure suivante).
     */
    public Duration avance(Instant maintenant, Duration reel) {
        return Duration.ofMillis(Math.round(secondesEcoulees(maintenant, maintenant.plus(reel)) * 1000));
    }

    public boolean simulee() {
        return simulee;
    }

    public Instant maintenant() {
        return horloge.instant();
    }
}
