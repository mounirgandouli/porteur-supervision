package tn.tukhnanutha.telemetrie.diffusion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Remplace Kafka quand supervision.kafka.enabled=false : rien n'est diffusé. */
@Component
@ConditionalOnProperty(prefix = "supervision.kafka", name = "enabled", havingValue = "false")
public class PublicateurSupervisionJournal implements PublicateurSupervision {

    private static final Logger log = LoggerFactory.getLogger(PublicateurSupervisionJournal.class);

    @Override
    public void publierMesure(MesureDiffusee mesure) {
        log.debug("Kafka désactivé, mesure de {} non diffusée", mesure.porteurCode());
    }

    @Override
    public void publierStatut(ChangementStatut changement) {
        log.debug("Kafka désactivé, statut {} de {} non diffusé", changement.nouveauStatut(), changement.porteurCode());
    }
}
