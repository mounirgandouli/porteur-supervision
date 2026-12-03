package tn.tukhnanutha.simulateur;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;
import tn.tukhnanutha.simulateur.config.SimulateurProperties;
import tn.tukhnanutha.simulateur.kafka.EvenementPanne;
import tn.tukhnanutha.simulateur.kafka.PublicationPannes;
import tn.tukhnanutha.simulateur.modele.CoeurPorteur;
import tn.tukhnanutha.simulateur.modele.FichePorteur;
import tn.tukhnanutha.simulateur.modele.Panne;
import tn.tukhnanutha.simulateur.modele.ParcSimule;
import tn.tukhnanutha.simulateur.modele.PorteurVirtuel;
import tn.tukhnanutha.simulateur.mqtt.PublicateurMqtt;
import tn.tukhnanutha.simulateur.mqtt.SeveritePanne;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Fait avancer tout le parc à intervalle régulier et publie la télémétrie.
 * La composition du parc vient du service Parc (voir SynchroniseurParc).
 */
@Component
public class MoteurSimulation {

    private static final Logger log = LoggerFactory.getLogger(MoteurSimulation.class);

    private final SimulateurProperties proprietes;
    private final PublicateurMqtt publicateur;
    private final Random aleatoire;
    private final PublicationPannes publicationPannes;
    private final ParcSimule parc = new ParcSimule();
    /** Pannes en cours de chaque Porteur au tick précédent : les différences sont publiées (étiquettes de l'IA, BF8). */
    private final Map<String, Set<String>> pannesPrecedentes = new HashMap<>();

    private double heureSimulee;
    private long nombreTicks;

    public MoteurSimulation(SimulateurProperties proprietes, PublicateurMqtt publicateur) {
        this(proprietes, publicateur, PublicationPannes.AUCUNE);
    }

    @Autowired
    public MoteurSimulation(SimulateurProperties proprietes, PublicateurMqtt publicateur,
                            PublicationPannes publicationPannes) {
        this.proprietes = proprietes;
        this.publicateur = publicateur;
        this.publicationPannes = publicationPannes;
        this.aleatoire = new Random(proprietes.graine());
        this.heureSimulee = proprietes.heureDepart();
        log.info("Accélération x{} : en attente du registre du service Parc", proprietes.acceleration());
    }

    /** Aligne les Porteurs simulés sur le registre du parc (ajouts, retraits, déplacements). */
    public void appliquerRegistre(List<FichePorteur> fiches) {
        publicateur.synchroniser(fiches);
        ParcSimule.Bilan bilan = parc.synchroniser(fiches, aleatoire);
        if (bilan.aChange()) {
            log.info("Registre du parc appliqué : {} ajouté(s), {} retiré(s), {} modifié(s) ; {} Porteurs simulés",
                    bilan.ajoutes(), bilan.retires(), bilan.modifies(), parc.taille());
        }
    }

    public int nombrePorteurs() {
        return parc.taille();
    }

    /**
     * Panne forcée pour une démonstration. Synchronisé avec le tick : la commande arrive sur le thread MQTT.
     *
     * @return false si aucun Porteur simulé ne porte ce code
     */
    public synchronized boolean forcerPanne(String code, Panne panne, int dureeTicks) {
        PorteurVirtuel porteur = parc.trouver(code);
        if (porteur == null) return false;
        porteur.forcerPanne(panne, dureeTicks);
        log.info("Démo : panne {} forcée sur {} pendant {} envois (batterie {} %)", panne, code, dureeTicks,
                Math.round(porteur.batteriePct()));
        return true;
    }

    public synchronized boolean forcerPanne(String code, Panne panne, int dureeTicks, SeveritePanne severite) {
        PorteurVirtuel porteur = parc.trouver(code);
        if (porteur == null) {
            return false;
        }
        porteur.forcerPanne(panne, dureeTicks, severite);
        if (panne == Panne.AUCUNE) {
            log.info("Démo : état simulé de {} restauré", code);
        } else {
            log.info("Démo : panne {} ({}) forcée sur {} pendant {} envois (batterie {} %)", panne, severite, code, dureeTicks,
                    Math.round(porteur.batteriePct()));
        }
        return true;
    }

    /**
     * Démonstration BF8 : dégradation lente de la batterie, jusqu'à une intervention (ou AUCUNE).
     *
     * @return false si aucun Porteur simulé ne porte ce code
     */
    public synchronized boolean forcerDegradation(String code) {
        PorteurVirtuel porteur = parc.trouver(code);
        if (porteur == null) return false;
        porteur.forcerDegradation();
        log.info("Démo : dégradation lente permanente de la batterie de {} (batterie {} %)", code,
                Math.round(porteur.batteriePct()));
        return true;
    }

    public synchronized boolean forcerDegradation(String code, SeveritePanne severite, int dureeTicks) {
        PorteurVirtuel porteur = parc.trouver(code);
        if (porteur == null) {
            return false;
        }
        porteur.forcerDegradation(severite, dureeTicks);
        log.info("Démo : dégradation lente batterie ({}) de {} pendant {} envois", severite, code, dureeTicks);
        return true;
    }

    /** Dégradation lente en cours (tests). */
    public synchronized boolean degradationEnCours(String code) {
        PorteurVirtuel porteur = parc.trouver(code);
        return porteur != null && porteur.degradationEnCours();
    }

    /** Démonstration : la prochaine commande reçue par ce Porteur échouera. */
    public synchronized boolean forcerEchecProchaineCommande(String code) {
        PorteurVirtuel porteur = parc.trouver(code);
        if (porteur == null) {
            return false;
        }
        porteur.forcerEchecProchaineCommande();
        log.info("Démo : la prochaine commande de {} échouera", code);
        return true;
    }

    /**
     * Fin d'une intervention sur site (BF7). Synchronisé avec le tick : l'événement arrive sur le thread Kafka.
     *
     * @return false si aucun Porteur simulé ne porte ce code
     */
    public synchronized boolean terminerIntervention(String code, Long interventionId) {
        PorteurVirtuel porteur = parc.trouver(code);
        if (porteur == null) {
            return false;
        }
        log.info("Intervention {} terminée sur {} : {}", interventionId, code, porteur.reparerSurSite());
        return true;
    }

    /**
     * Intervention préventive (ou corrective) terminée sur le domaine ENERGIE : répare seulement la batterie
     * (panne BATTERIE ou DEGRADATION_BATTERIE en cours) ; les autres pannes simulées restent.
     *
     * @return false si aucun Porteur simulé ne porte ce code
     */
    public synchronized boolean terminerInterventionEnergie(String code, Long interventionId) {
        PorteurVirtuel porteur = parc.trouver(code);
        if (porteur == null) {
            return false;
        }
        log.info("Intervention {} (énergie) terminée sur {} : {}", interventionId, code, porteur.reparerBatterieSurSite());
        return true;
    }

    public enum Joignabilite { ABSENT, INJOIGNABLE, JOIGNABLE }

    public record ResultatCommande(boolean reussie, String message) {
    }

    /** Un Porteur en panne réseau ne reçoit pas les commandes. */
    public synchronized Joignabilite joignabilite(String code) {
        PorteurVirtuel porteur = parc.trouver(code);
        if (porteur == null) {
            return Joignabilite.ABSENT;
        }
        return porteur.estInjoignable() ? Joignabilite.INJOIGNABLE : Joignabilite.JOIGNABLE;
    }

    /**
     * Applique une commande à distance (BF6). Une part des commandes échoue au hasard
     * (simulateur.probabilite-echec-commande) pour tester le statut ECHOUEE de bout en bout.
     */
    public synchronized ResultatCommande executerCommande(String code, String type, Map<String, Object> parametres) {
        PorteurVirtuel porteur = parc.trouver(code);
        if (porteur == null) {
            return new ResultatCommande(false, "Porteur non simulé");
        }
        if (porteur.consommerEchecForce()) {
            return new ResultatCommande(false, "Échec forcé (démonstration)");
        }
        if (aleatoire.nextDouble() < proprietes.probabiliteEchecCommande()) {
            return new ResultatCommande(false, "Échec simulé de l'exécution (environ 5 % des commandes)");
        }
        Map<String, Object> p = parametres == null ? Map.of() : parametres;
        try {
            String message = switch (type) {
                case "REDEMARRER_COEUR" -> porteur.redemarrer(CoeurPorteur.valueOf(String.valueOf(p.get("coeur"))));
                case "MODE_ECONOMIE" -> {
                    boolean actif = Boolean.parseBoolean(String.valueOf(p.get("actif")));
                    porteur.activerModeEconomie(actif);
                    yield actif ? "Mode économie activé" : "Mode économie désactivé";
                }
                case "CHANGER_CONTENU_ECRAN" -> {
                    porteur.changerContenuEcran(String.valueOf(p.get("contenuId")));
                    yield "Contenu « " + p.get("contenuId") + " » affiché";
                }
                default -> throw new IllegalArgumentException("Commande inconnue : " + type);
            };
            log.info("Commande {} sur {} : {}", type, code, message);
            return new ResultatCommande(true, message);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return new ResultatCommande(false, e.getMessage());
        }
    }

    /** Panne en cours d'un Porteur simulé, ou null s'il n'est pas simulé. */
    public synchronized Panne panneDe(String code) {
        PorteurVirtuel porteur = parc.trouver(code);
        return porteur == null ? null : porteur.panne();
    }

    /** Pannes injectées en cours sur un Porteur (celles que la télémétrie recopie) ; null s'il n'est pas simulé. */
    public synchronized Set<String> pannesSimuleesDe(String code) {
        PorteurVirtuel porteur = parc.trouver(code);
        return porteur == null ? null : porteur.pannesSimulees();
    }

    /** Début et fin de chaque panne, publiés sur le topic « pannes » : l'IA s'en sert comme étiquettes (BF8). */
    void publierChangementsPannes(PorteurVirtuel porteur, Instant maintenant) {
        Set<String> avant = pannesPrecedentes.getOrDefault(porteur.code(), Set.of());
        Set<String> apres = porteur.pannesEnCours();
        if (avant.equals(apres)) {
            return;
        }
        String heure = PorteurVirtuel.formaterHeure(heureSimulee);
        double batterie = Math.round(porteur.batteriePct() * 10) / 10.0;
        for (String panne : apres) {
            if (!avant.contains(panne)) {
                publicationPannes.publier(new EvenementPanne(porteur.code(), panne, EvenementPanne.Etat.DEBUT,
                        maintenant, heure, batterie));
            }
        }
        Set<String> finies = new HashSet<>(avant);
        finies.removeAll(apres);
        for (String panne : finies) {
            publicationPannes.publier(new EvenementPanne(porteur.code(), panne, EvenementPanne.Etat.FIN,
                    maintenant, heure, batterie));
        }
        pannesPrecedentes.put(porteur.code(), apres);
    }

    @Scheduled(fixedRateString = "${simulateur.intervalle-ms}")
    public synchronized void tick() {
        if (!publicateur.estPret()) {
            return;
        }
        double dtSimuleSecondes = proprietes.intervalleMs() / 1000.0 * proprietes.acceleration();
        heureSimulee = (heureSimulee + dtSimuleSecondes / 3600.0) % 24;
        Instant maintenant = Instant.now();

        int envoyes = 0;
        for (PorteurVirtuel porteur : parc.porteurs()) {
            var telemetrie = porteur.avancer(dtSimuleSecondes, maintenant, heureSimulee,
                    aleatoire, (proprietes.pannesAleatoires() ? proprietes.probabilitePanne() : 0));
            if (telemetrie.isPresent()) {
                publicateur.publier(telemetrie.get());
                envoyes++;
            }
            publierChangementsPannes(porteur, maintenant);
        }
        pannesPrecedentes.keySet().retainAll(parc.porteurs().stream().map(PorteurVirtuel::code).toList());

        nombreTicks++;
        if (nombreTicks % 12 == 0) {
            long enPanne = parc.porteurs().stream().filter(p -> !p.pannesEnCours().isEmpty()).count();
            log.info("Heure simulée {} | {} messages envoyés | {} Porteurs en panne",
                    PorteurVirtuel.formaterHeure(heureSimulee), envoyes, enPanne);
        }
    }
}
