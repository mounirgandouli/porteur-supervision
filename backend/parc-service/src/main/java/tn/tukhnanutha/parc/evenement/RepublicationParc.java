package tn.tukhnanutha.parc.evenement;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import tn.tukhnanutha.parc.depot.PorteurRepository;
import tn.tukhnanutha.parc.domaine.Porteur;

import java.time.Instant;

/**
 * Réécrit sur le topic « parc », à chaque démarrage, la fiche de tous les Porteurs de la base (la base fait foi).
 * Le topic étant compacté, seul le dernier événement de chaque Porteur subsiste ; cette republication répare un topic
 * dont la rétention avait effacé les Porteurs anciens (et tout écart futur). L'événement est une MODIFICATION portant
 * l'horodatage de la dernière modification du Porteur : les consommateurs le rejouent sans effet (mêmes statuts, pas de
 * nouvelle transition, aucune alerte ni intervention plus récente ne peut être touchée) et deux démarrages successifs
 * produisent le même message, que la compaction fusionne.
 */
@Component
@ConditionalOnProperty(prefix = "parc.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RepublicationParc {

    private static final Logger log = LoggerFactory.getLogger(RepublicationParc.class);

    private final PorteurRepository porteurs;
    private final PublicateurEvenements publicateur;

    public RepublicationParc(PorteurRepository porteurs, PublicateurEvenements publicateur) {
        this.porteurs = porteurs;
        this.publicateur = publicateur;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void republierAuDemarrage() {
        try {
            republier();
        } catch (RuntimeException e) {
            log.warn("Republication du parc impossible : {}", e.getMessage());
        }
    }

    /** @return le nombre de fiches republiées */
    public int republier() {
        int n = 0;
        for (Porteur p : porteurs.findAllByOrderByCodeAsc()) {
            Instant quand = p.getModifieAt() != null ? p.getModifieAt() : p.getCreeAt();
            publicateur.publier(new EvenementParc(TypeEvenementParc.MODIFICATION, p.getCode(), quand,
                    EvenementParc.SOURCE, null, FichePorteur.depuis(p)));
            n++;
        }
        log.info("Parc republié sur le topic compacté : {} fiches", n);
        return n;
    }
}
