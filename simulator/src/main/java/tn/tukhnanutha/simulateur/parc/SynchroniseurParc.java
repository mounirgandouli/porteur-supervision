package tn.tukhnanutha.simulateur.parc;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import tn.tukhnanutha.simulateur.MoteurSimulation;
import tn.tukhnanutha.simulateur.config.SimulateurProperties;
import tn.tukhnanutha.simulateur.modele.FichePorteur;
import tn.tukhnanutha.simulateur.modele.GenerateurParc;
import tn.tukhnanutha.simulateur.modele.PorteurVirtuel;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Random;

/**
 * Relit le registre du service Parc au démarrage puis périodiquement :
 * un Porteur ajouté dans l'interface est simulé sans redémarrer le simulateur.
 * Si le parc est entièrement vide, crée le jeu de données initial (les 24 Porteurs historiques).
 */
@Component
public class SynchroniseurParc {

    private static final Logger log = LoggerFactory.getLogger(SynchroniseurParc.class);

    private final ClientParc client;
    private final MoteurSimulation moteur;
    private final SimulateurProperties proprietes;
    private boolean injoignable;

    public SynchroniseurParc(ClientParc client, MoteurSimulation moteur, SimulateurProperties proprietes) {
        this.client = client;
        this.moteur = moteur;
        this.proprietes = proprietes;
    }

    @Scheduled(fixedDelayString = "${parc.periode-synchronisation-ms}")
    public void synchroniser() {
        try {
            List<FichePorteur> fiches = client.lister();
            if (fiches.isEmpty()) {
                amorcer();
                fiches = client.lister();
            }
            moteur.appliquerRegistre(fiches);
            if (injoignable) {
                log.info("Service Parc de nouveau joignable");
                injoignable = false;
            }
        } catch (RestClientException e) {
            injoignable = true;
            log.warn("Service Parc injoignable ({}){} : on continue avec les {} Porteurs connus",
                    e.getMessage(), indice(e), moteur.nombrePorteurs());
        }
    }

    /**
     * Un 401 ou un 403 n'est pas une panne réseau : le jeton est refusé. Cause rencontrée en migration : le compte de
     * service du client « simulateur » avait perdu ses rôles SIMULATEUR et IDENTIFIANTS_MQTT, et plus aucune mesure n'était émise.
     */
    static String indice(RestClientException e) {
        if (e instanceof org.springframework.web.client.RestClientResponseException r
                && (r.getStatusCode().value() == 401 || r.getStatusCode().value() == 403)) {
            return " - jeton refusé : vérifier que le compte de service du client « simulateur » porte les rôles "
                    + "SIMULATEUR et IDENTIFIANTS_MQTT (voir docs/securite.md)";
        }
        return "";
    }

    /** Même graine que l'ancienne génération locale : on retrouve exactement les mêmes codes, types et positions. */
    private void amorcer() {
        List<PorteurVirtuel> initiaux = GenerateurParc.generer(proprietes.nombrePorteurs(), new Random(proprietes.graine()));
        log.info("Parc vide : création du jeu de données initial ({} Porteurs)", initiaux.size());
        LocalDate aujourdhui = LocalDate.now(ZoneOffset.UTC);
        for (PorteurVirtuel p : initiaux) {
            try {
                client.creer(new NouveauPorteur(p.code(), p.type(), p.ville(), p.latitude(), p.longitude(), aujourdhui));
            } catch (HttpClientErrorException.Conflict e) {
                log.debug("{} existe déjà", p.code());
            }
        }
    }
}
