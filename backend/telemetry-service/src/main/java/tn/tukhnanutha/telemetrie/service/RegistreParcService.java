package tn.tukhnanutha.telemetrie.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.tukhnanutha.telemetrie.depot.AlerteActiveRepository;
import tn.tukhnanutha.telemetrie.depot.MesureRepository;
import tn.tukhnanutha.telemetrie.depot.PorteurRepository;
import tn.tukhnanutha.telemetrie.domaine.Porteur;
import tn.tukhnanutha.telemetrie.parc.EvenementParc;
import tn.tukhnanutha.telemetrie.parc.FichePorteur;

/** Applique les événements du service Parc au registre local des Porteurs. Idempotent. */
@Service
public class RegistreParcService {

    private static final Logger log = LoggerFactory.getLogger(RegistreParcService.class);

    private final PorteurRepository porteurs;
    private final MesureRepository mesures;
    private final AlerteActiveRepository alertesActives;

    public RegistreParcService(PorteurRepository porteurs, MesureRepository mesures,
                               AlerteActiveRepository alertesActives) {
        this.porteurs = porteurs;
        this.mesures = mesures;
        this.alertesActives = alertesActives;
    }

    @Transactional
    public void appliquer(EvenementParc evenement) {
        switch (evenement.type()) {
            case PREMIERE_CONNEXION -> {
                // émis par ce service : rien à appliquer
            }
            case SUPPRESSION -> supprimer(evenement.porteurCode());
            default -> {
                if (evenement.porteur() == null) {
                    log.warn("Événement {} sans fiche pour {}, ignoré", evenement.type(), evenement.porteurCode());
                    return;
                }
                enregistrerFiche(evenement.porteur());
            }
        }
    }

    private void enregistrerFiche(FichePorteur fiche) {
        Porteur porteur = porteurs.findById(fiche.code()).orElseGet(() -> new Porteur(fiche.code(), fiche.type()));
        var ancienStatut = porteur.getStatutParc();
        porteur.appliquerFiche(fiche.type(), fiche.ville(), fiche.latitude(), fiche.longitude(), fiche.statut());
        porteurs.save(porteur);
        if (ancienStatut != fiche.statut()) {
            log.info("Registre : {} {} -> {}", fiche.code(), ancienStatut == null ? "inconnu" : ancienStatut, fiche.statut());
        }
    }

    private void supprimer(String code) {
        if (porteurs.existsById(code)) {
            mesures.deleteByPorteurCode(code);
            alertesActives.deleteByPorteurCode(code);
            porteurs.deleteById(code);
            log.info("Registre : {} supprimé", code);
        }
    }
}
