package tn.tukhnanutha.parc.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.tukhnanutha.parc.depot.DeplacementRepository;
import tn.tukhnanutha.parc.depot.PorteurRepository;
import tn.tukhnanutha.parc.domaine.Deplacement;
import tn.tukhnanutha.parc.domaine.OperationRefuseeException;
import tn.tukhnanutha.parc.domaine.Porteur;
import tn.tukhnanutha.parc.domaine.StatutParc;
import tn.tukhnanutha.parc.dto.DemandeDeplacement;
import tn.tukhnanutha.parc.dto.DeplacementDto;
import tn.tukhnanutha.parc.dto.ModificationPorteur;
import tn.tukhnanutha.parc.dto.NouveauPorteur;
import tn.tukhnanutha.parc.dto.PorteurDto;
import tn.tukhnanutha.parc.evenement.EvenementParc;
import tn.tukhnanutha.parc.evenement.FichePorteur;
import tn.tukhnanutha.parc.evenement.TypeEvenementParc;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Gestion du parc (BF2). Chaque opération réussie lève un EvenementParc,
 * diffusé sur Kafka après le commit par RelaisEvenements.
 */
@Service
public class ParcService {

    private static final Logger log = LoggerFactory.getLogger(ParcService.class);

    private final PorteurRepository porteurs;
    private final DeplacementRepository deplacements;
    private final ApplicationEventPublisher evenements;
    private final Clock horloge;
    private final tn.tukhnanutha.parc.mqtt.ProvisionnementMqtt mqtt;

    public ParcService(PorteurRepository porteurs, DeplacementRepository deplacements,
                       ApplicationEventPublisher evenements, Clock horloge, tn.tukhnanutha.parc.mqtt.ProvisionnementMqtt mqtt) {
        this.porteurs = porteurs;
        this.deplacements = deplacements;
        this.evenements = evenements;
        this.horloge = horloge;
        this.mqtt = mqtt;
    }

    @Transactional(readOnly = true)
    public List<PorteurDto> lister(boolean inclureRetires) {
        List<Porteur> liste = inclureRetires
                ? porteurs.findAllByOrderByCodeAsc()
                : porteurs.findByStatutNotOrderByCodeAsc(StatutParc.RETIRE);
        return liste.stream().map(PorteurDto::depuis).toList();
    }

    @Transactional(readOnly = true)
    public PorteurDto trouver(String code) {
        return PorteurDto.depuis(charger(code));
    }

    /** Historique des déplacements, du plus récent au plus ancien. */
    @Transactional(readOnly = true)
    public List<DeplacementDto> deplacements(String code) {
        charger(code);
        return deplacements.findByPorteurCodeOrderByEffectueAtDescIdDesc(code).stream()
                .map(DeplacementDto::depuis).toList();
    }

    @Transactional
    public PorteurDto ajouter(NouveauPorteur demande) {
        String code = demande.code().trim().toUpperCase(Locale.ROOT);
        if (porteurs.existsById(code)) {
            // Un code reste réservé même après retrait : l'historique d'un Porteur ne doit pas se mélanger avec un autre.
            throw new OperationRefuseeException("Le code %s est déjà utilisé".formatted(code));
        }
        Porteur porteur = new Porteur(code, demande.type(), demande.ville().trim(),
                demande.latitude(), demande.longitude(), demande.dateMiseEnServicePrevue(), horloge.instant());
        porteurs.save(porteur);
        String secret = mqtt.creer(code);
        log.info("Porteur {} ajouté au parc (type {}, {})", code, porteur.getType(), porteur.getVille());
        publier(TypeEvenementParc.AJOUT, porteur, null);
        return PorteurDto.depuis(porteur).avecMotDePasseMqtt(secret);
    }

    @Transactional
    public PorteurDto modifier(String code, ModificationPorteur demande) {
        Porteur porteur = charger(code);
        Instant maintenant = horloge.instant();
        porteur.modifier(demande.type(), demande.dateMiseEnServicePrevue(), maintenant);
        // Renvoyer la position actuelle est toujours accepté ; la changer n'est permis qu'en PLANIFIE.
        if (demande.avecPosition()
                && !porteur.estA(demande.ville().trim(), demande.latitude(), demande.longitude())) {
            porteur.corrigerPosition(demande.ville().trim(), demande.latitude(), demande.longitude(), maintenant);
            log.info("Position de {} corrigée : {} ({}, {})", code, porteur.getVille(),
                    porteur.getLatitude(), porteur.getLongitude());
        }
        publier(TypeEvenementParc.MODIFICATION, porteur, null);
        return PorteurDto.depuis(porteur);
    }

    @Transactional
    public DeplacementDto deplacer(String code, DemandeDeplacement demande) {
        Porteur porteur = charger(code);
        Deplacement trace = porteur.deplacer(demande.ville().trim(), demande.latitude(), demande.longitude(),
                demande.motif().trim(), horloge.instant());
        deplacements.save(trace);
        log.info("Porteur {} déplacé de {} à {} : {}", code, trace.getAncienneVille(), trace.getNouvelleVille(),
                trace.getMotif());
        publier(TypeEvenementParc.DEPLACEMENT, porteur, trace.getMotif());
        return DeplacementDto.depuis(trace);
    }

    @Transactional
    public PorteurDto mettreEnMaintenance(String code, String motif) {
        Porteur porteur = charger(code);
        porteur.mettreEnMaintenance(motif.trim(), horloge.instant());
        publier(TypeEvenementParc.MAINTENANCE_DEBUT, porteur, porteur.getMotifMaintenance());
        return PorteurDto.depuis(porteur);
    }

    @Transactional
    public PorteurDto terminerMaintenance(String code) {
        Porteur porteur = charger(code);
        porteur.terminerMaintenance(horloge.instant());
        publier(TypeEvenementParc.MAINTENANCE_FIN, porteur, null);
        return PorteurDto.depuis(porteur);
    }

    /** Archivage : le Porteur reste consultable, sa télémétrie sera rejetée. */
    @Transactional
    public PorteurDto retirer(String code, String motif) {
        Porteur porteur = porteurs.verrouiller(code).orElseThrow(() -> new PorteurIntrouvableException(code));
        porteur.retirer(motif.trim(), horloge.instant());
        mqtt.revoquer(code);
        log.info("Porteur {} retiré du parc : {}", code, porteur.getMotifRetrait());
        publier(TypeEvenementParc.RETRAIT, porteur, porteur.getMotifRetrait());
        return PorteurDto.depuis(porteur);
    }

    /** Suppression définitive, seulement pour un Porteur planifié qui ne s'est jamais connecté. */
    @Transactional
    public void supprimer(String code) {
        Porteur porteur = porteurs.verrouiller(code).orElseThrow(() -> new PorteurIntrouvableException(code));
        if (!porteur.estSupprimable()) {
            throw new OperationRefuseeException(
                    "Seul un Porteur planifié jamais connecté peut être supprimé ; retirez plutôt %s".formatted(code));
        }
        mqtt.revoquer(code);
        deplacements.deleteByPorteurCode(code);
        porteurs.delete(porteur);
        log.info("Porteur {} supprimé définitivement", code);
        evenements.publishEvent(new EvenementParc(TypeEvenementParc.SUPPRESSION, code, horloge.instant(),
                EvenementParc.SOURCE, null, null));
    }

    /** Appelé quand la Télémétrie signale le premier message d'un Porteur. Idempotent. */
    @Transactional
    public void enregistrerPremiereConnexion(String code, Instant recueA) {
        Porteur porteur = porteurs.findById(code).orElse(null);
        if (porteur == null) {
            log.warn("Première connexion signalée pour {}, inconnu du parc", code);
            return;
        }
        if (porteur.enregistrerPremiereConnexion(recueA != null ? recueA : horloge.instant())) {
            log.info("Porteur {} : PLANIFIE -> EN_SERVICE (premier message reçu)", code);
            publier(TypeEvenementParc.MISE_EN_SERVICE, porteur, null);
        }
    }

    private Porteur charger(String code) {
        return porteurs.findById(code).orElseThrow(() -> new PorteurIntrouvableException(code));
    }

    private void publier(TypeEvenementParc type, Porteur porteur, String motif) {
        evenements.publishEvent(new EvenementParc(type, porteur.getCode(), horloge.instant(),
                EvenementParc.SOURCE, motif, FichePorteur.depuis(porteur)));
    }
}
