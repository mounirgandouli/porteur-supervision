package tn.tukhnanutha.campagnes.kafka;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.campagnes.diffusion.EtatEcrans;

/**
 * Lit {@code parc}, {@code mesures}, {@code statuts} et {@code alertes}. L'état étant gardé en mémoire, chaque démarrage
 * utilise un groupe neuf : {@code parc} et {@code statuts} sont relus depuis le début, {@code mesures} et
 * {@code alertes} depuis la fin (les mesures arrivent toutes les 5 s ; alert-service rediffuse ses alertes actives au
 * démarrage). Aucune exception ne sort d'un écouteur : un message illisible est journalisé et ignoré.
 */
@Component
@ConditionalOnProperty(prefix = "campagnes.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AbonnesCampagnes {

    private static final Logger log = LoggerFactory.getLogger(AbonnesCampagnes.class);

    private final EtatEcrans etat;
    private final ObjectMapper json;

    public AbonnesCampagnes(EtatEcrans etat, ObjectMapper json) {
        this.etat = etat;
        this.json = json;
    }

    @KafkaListener(topics = "${campagnes.kafka.topic-parc}",
            groupId = "campagne-service-parc-#{T(java.util.UUID).randomUUID()}",
            properties = "auto.offset.reset=earliest")
    public void parc(String charge) {
        try {
            etat.appliquerParc(json.readValue(charge, Messages.EvenementParc.class));
        } catch (Exception e) {
            log.warn("Événement du parc ignoré ({}) : {}", e.getClass().getSimpleName(), e.getMessage());
        }
    }

    @KafkaListener(topics = "${campagnes.kafka.topic-mesures}",
            groupId = "campagne-service-mesures-#{T(java.util.UUID).randomUUID()}",
            properties = "auto.offset.reset=latest")
    public void mesures(String charge) {
        try {
            etat.appliquerMesure(json.readValue(charge, Messages.MesureRecue.class));
        } catch (Exception e) {
            log.warn("Mesure ignorée ({}) : {}", e.getClass().getSimpleName(), e.getMessage());
        }
    }

    @KafkaListener(topics = "${campagnes.kafka.topic-statuts}",
            groupId = "campagne-service-statuts-#{T(java.util.UUID).randomUUID()}",
            properties = "auto.offset.reset=earliest")
    public void statuts(String charge) {
        try {
            etat.appliquerStatut(json.readValue(charge, Messages.ChangementStatut.class));
        } catch (Exception e) {
            log.warn("Changement de statut ignoré ({}) : {}", e.getClass().getSimpleName(), e.getMessage());
        }
    }

    @KafkaListener(topics = "${campagnes.kafka.topic-alertes}",
            groupId = "campagne-service-alertes-#{T(java.util.UUID).randomUUID()}",
            properties = "auto.offset.reset=latest")
    public void alertes(String charge) {
        try {
            etat.appliquerAlerte(lireAlerte(charge, json));
        } catch (Exception e) {
            log.warn("Alerte ignorée ({}) : {}", e.getClass().getSimpleName(), e.getMessage());
        }
    }

    /** Lit l'enveloppe {"type", "alerte"} comme les anciens messages où l'alerte était à la racine. */
    static Messages.AlerteRecue lireAlerte(String charge, ObjectMapper json) throws Exception {
        JsonNode racine = json.readTree(charge);
        JsonNode alerte = racine.has("alerte") ? racine.get("alerte") : racine;
        return json.treeToValue(alerte, Messages.AlerteRecue.class);
    }
}
