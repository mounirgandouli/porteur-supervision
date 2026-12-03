package tn.tukhnanutha.campagnes.kafka;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Sans Kafka (tests, démarrage sans courtier) : les événements sont seulement journalisés. */
@Component
@ConditionalOnProperty(prefix = "campagnes.kafka", name = "enabled", havingValue = "false")
public class PublicateurCampagnesJournal implements PublicateurCampagnes {

    private static final Logger JOURNAL = LoggerFactory.getLogger(PublicateurCampagnesJournal.class);

    @Override
    public void publier(EvenementInterruption e) {
        JOURNAL.info("{} {} {} campagne {} ({})", e.type(), e.porteurCode(), e.cause(), e.campagneId(), e.campagneTitre());
    }
}
