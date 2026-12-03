package tn.tukhnanutha.telemetrie.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.tukhnanutha.telemetrie.depot.PorteurRepository;
import tn.tukhnanutha.telemetrie.domaine.Porteur;
import tn.tukhnanutha.telemetrie.domaine.StatutParc;
import tn.tukhnanutha.telemetrie.service.PorteurIntrouvableException;

import java.util.List;

/** Pannes forcées pour les démonstrations : vérifie la demande puis la transmet au simulateur. */
@Service
@ConditionalOnProperty(prefix = "demo", name = "enabled", havingValue = "true", matchIfMissing = true)
public class DemoService {

    private static final Logger log = LoggerFactory.getLogger(DemoService.class);

    private final PorteurRepository porteurs;
    private final EnvoiPannes envoi;
    private final DemoProprietes proprietes;

    public DemoService(PorteurRepository porteurs, EnvoiPannes envoi, DemoProprietes proprietes) {
        this.porteurs = porteurs;
        this.envoi = envoi;
        this.proprietes = proprietes;
    }

    public ConfigurationDemoDto configuration() {
        return new ConfigurationDemoDto(proprietes.periodeEnvoiSecondes(), DemandePanne.DUREE_PAR_DEFAUT,
                DemandePanne.DUREE_MAX, proprietes.maxCommandesGroupe());
    }

    /** Seul un Porteur supervisé (déjà émis, non retiré) peut recevoir une panne : c'est forcément un Porteur simulé. */
    @Transactional(readOnly = true)
    public CommandePanne forcerPanne(DemandePanne demande) {
        String code = demande.porteurCode().trim();
        Porteur porteur = porteurs.findById(code)
                .filter(p -> p.getDerniereMesureAt() != null && p.getStatutParc() != StatutParc.RETIRE)
                .orElseThrow(() -> new PorteurIntrouvableException(code));
        if (demande.panne() == PanneSimulee.ECRAN && !porteur.getType().avecEcran()) {
            throw new DemandeRefuseeException("%s est de type %s : il n'a pas d'écran".formatted(code, porteur.getType()));
        }
        CommandePanne commande = new CommandePanne(code, demande.panne(), demande.dureeEffective(), demande.severiteEffective());
        envoi.envoyer(commande);
        log.info("Démo : panne {} envoyée au simulateur pour {} ({} envois)", commande.panne(), code, commande.dureeTicks());
        return commande;
    }

    /** Diffuse une ou plusieurs pannes aux Porteurs supervisés correspondant au filtre demandé. */
    @Transactional(readOnly = true)
    public ResultatPannesGroupe forcerPannesGroupe(DemandePannesGroupe demande) {
        List<Porteur> cible = porteurs.findByDerniereMesureAtIsNotNullAndStatutParcNotOrderByCodeAsc(StatutParc.RETIRE)
                .stream().filter(p -> switch (demande.portee()) {
                    case PARC -> true;
                    case VILLE -> p.getVille() != null && p.getVille().equalsIgnoreCase(demande.ville().trim());
                    case TYPE -> p.getType() == demande.type();
                }).toList();
        java.util.Set<PanneSimulee> pannes = new java.util.LinkedHashSet<>(demande.pannes());
        int ignoresSansEcran = 0;
        int aEnvoyer = 0;
        for (Porteur p : cible) {
            for (PanneSimulee panne : pannes) {
                if (panne == PanneSimulee.ECRAN && !p.getType().avecEcran()) {
                    ignoresSansEcran++;
                } else {
                    aEnvoyer++;
                }
            }
        }
        // Le plafond est contrôlé avant le premier envoi : une demande refusée ne part jamais à moitié.
        if (aEnvoyer > proprietes.maxCommandesGroupe()) {
            throw new DemandeRefuseeException(("Cette demande enverrait %d commandes (maximum %d) : "
                    + "réduisez la portée, le nombre de pannes ou ciblez une ville ou un type.")
                    .formatted(aEnvoyer, proprietes.maxCommandesGroupe()));
        }
        int commandes = 0;
        int duree = demande.dureeEffective();
        for (Porteur p : cible) {
            for (PanneSimulee panne : pannes) {
                if (panne == PanneSimulee.ECRAN && !p.getType().avecEcran()) {
                    continue;
                }
                envoi.envoyer(new CommandePanne(p.getCode(), panne, duree, demande.severiteEffective()));
                commandes++;
                log.info("Démo groupée : panne {} ({}) envoyée à {} pendant {} envois", panne,
                        demande.severiteEffective(), p.getCode(), duree);
            }
        }
        String filtre = switch (demande.portee()) {
            case PARC -> "tout le parc";
            case VILLE -> demande.ville().trim();
            case TYPE -> "type " + demande.type();
        };
        return new ResultatPannesGroupe(cible.size(), commandes, ignoresSansEcran, demande.portee(), filtre);
    }
}
