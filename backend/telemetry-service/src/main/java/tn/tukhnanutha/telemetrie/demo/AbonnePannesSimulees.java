package tn.tukhnanutha.telemetrie.demo;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.telemetrie.depot.PorteurRepository;
import tn.tukhnanutha.telemetrie.service.ReessaiOptimiste;

/**
 * Projette l'état actif des pannes de démonstration vers le DTO de supervision.
 * <p>
 * Deuxième consommateur du topic « pannes » du simulateur, à côté d'ia-service (étiquettes d'entraînement) : groupe
 * {@code telemetry-service-pannes-simulees}, offsets validés. Il ne sert qu'à la démonstration (carte, fiche Porteur) :
 * désactivé avec {@code demo.enabled=false}, comme le stockage des pannes joint aux mesures. Il écrit le même Porteur
 * que les mesures MQTT ; le conflit est arbitré par la version optimiste de l'entité (voir {@link ReessaiOptimiste}).
 */
@Component
@ConditionalOnProperty(name = {"supervision.kafka.enabled", "demo.enabled"}, havingValue = "true", matchIfMissing = true)
public class AbonnePannesSimulees {
    private static final Logger log = LoggerFactory.getLogger(AbonnePannesSimulees.class);
    private final ObjectMapper mapper;
    private final PorteurRepository porteurs;

    public AbonnePannesSimulees(ObjectMapper mapper, PorteurRepository porteurs) {
        this.mapper = mapper;
        this.porteurs = porteurs;
    }

    @KafkaListener(topics = "${supervision.kafka.topic-pannes:pannes}", groupId = "telemetry-service-pannes-simulees")
    public void recevoir(String charge) {
        try {
            EvenementPanneSimulee e = mapper.readValue(charge, EvenementPanneSimulee.class);
            if (e.porteurCode() == null || e.panne() == null || e.etat() == null) return;
            appliquer(e);
        } catch (Exception e) {
            log.warn("Événement de panne simulée ignoré : {}", e.getMessage());
        }
    }

    /** Relit le Porteur à chaque essai : une mesure validée entre-temps n'est jamais écrasée. */
    void appliquer(EvenementPanneSimulee e) {
        ReessaiOptimiste.executer(() -> porteurs.findById(e.porteurCode()).ifPresent(p -> {
            p.appliquerEtatPanneSimulee(e.panne(), e.etat() == EvenementPanneSimulee.Etat.DEBUT);
            porteurs.save(p);
        }));
    }
}
