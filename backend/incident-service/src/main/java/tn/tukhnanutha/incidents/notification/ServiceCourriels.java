package tn.tukhnanutha.incidents.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tn.tukhnanutha.incidents.IncidentsProperties;
import tn.tukhnanutha.incidents.depot.NotificationCourrielRepository;
import tn.tukhnanutha.incidents.domaine.NiveauEscalade;
import tn.tukhnanutha.incidents.domaine.NotificationCourriel;
import tn.tukhnanutha.incidents.domaine.PerimetreIncidents;
import tn.tukhnanutha.incidents.domaine.PolitiqueEscalade;
import tn.tukhnanutha.incidents.domaine.StatutNotification;
import tn.tukhnanutha.incidents.dto.IncidentDto;
import tn.tukhnanutha.incidents.service.ConsultationIncidents;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Envoie les e-mails des paliers d'escalade en attente. Rien n'est envoyé dans une transaction : on lit, on écrit aux
 * destinataires (annuaire puis SMTP), puis on enregistre le résultat. Un échec partiel est repris à la passe suivante en
 * n'écrivant qu'aux destinataires non encore servis ; après le nombre maximal d'essais, le palier passe en ECHEC (le
 * palier lui-même a eu lieu : il reste visible dans la chronologie de l'incident).
 */
@Service
public class ServiceCourriels {

    private static final Logger log = LoggerFactory.getLogger(ServiceCourriels.class);

    private final NotificationCourrielRepository notifications;
    private final ConsultationIncidents consultation;
    private final AnnuaireDestinataires annuaire;
    private final EnvoiCourriel envoi;
    private final IncidentsProperties proprietes;
    private final Clock horloge;
    private final TransactionTemplate transaction;

    public ServiceCourriels(NotificationCourrielRepository notifications, ConsultationIncidents consultation,
                            AnnuaireDestinataires annuaire, EnvoiCourriel envoi, IncidentsProperties proprietes,
                            Clock horloge, TransactionTemplate transaction) {
        this.notifications = notifications;
        this.consultation = consultation;
        this.annuaire = annuaire;
        this.envoi = envoi;
        this.proprietes = proprietes;
        this.horloge = horloge;
        this.transaction = transaction;
    }

    private record Travail(Long id, NiveauEscalade niveau, IncidentDto incident, Set<String> servis) {
    }

    public void expedier() {
        List<Long> ids = transaction.execute(s -> notifications.findByStatutOrderByIdAsc(StatutNotification.A_ENVOYER)
                .stream().map(NotificationCourriel::getId).toList());
        if (ids == null) {
            return;
        }
        for (Long id : ids) {
            try {
                traiter(id);
            } catch (RuntimeException e) {
                log.error("Notification {} non traitée ({}) : {}", id, e.getClass().getSimpleName(), e.getMessage());
            }
        }
    }

    private void traiter(Long id) {
        Travail travail = transaction.execute(s -> notifications.findById(id)
                .filter(n -> n.getStatut() == StatutNotification.A_ENVOYER)
                .map(n -> new Travail(n.getId(), n.getNiveau(),
                        consultation.detail(n.getIncidentId(), PerimetreIncidents.TOUT), n.servis()))
                .orElse(null));
        if (travail == null) {
            return;
        }
        Instant maintenant = horloge.instant();
        Set<String> nouveaux = new LinkedHashSet<>();
        String erreur = null;
        boolean complet = false;
        boolean sansDestinataire = false;
        try {
            PolitiqueEscalade.Cible cible = PolitiqueEscalade.cible(travail.niveau());
            List<Destinataire> avecAdresse = annuaire.destinataires(cible.role(), cible.filiale()).stream()
                    .filter(d -> {
                        boolean adresse = d.email() != null && !d.email().isBlank();
                        if (!adresse) {
                            log.warn("Compte {} sans adresse e-mail : ignoré pour {}", d.identifiant(), travail.niveau());
                        }
                        return adresse;
                    }).toList();
            if (avecAdresse.isEmpty() && travail.servis().isEmpty()) {
                sansDestinataire = true;
                log.warn("Aucun destinataire avec adresse e-mail pour {} de l'incident {}", travail.niveau(),
                        travail.incident().numero());
            } else {
                var courriel = RedactionCourriel.rediger(travail.incident(), travail.niveau(), maintenant,
                        proprietes.fuseau(), proprietes.urlInterface());
                complet = true;
                for (Destinataire d : avecAdresse) {
                    if (travail.servis().contains(d.identifiant())) {
                        continue;
                    }
                    try {
                        envoi.envoyer(d.email(), courriel.sujet(), courriel.corps());
                        nouveaux.add(d.identifiant());
                    } catch (RuntimeException e) {
                        complet = false;
                        erreur = "Envoi à " + d.identifiant() + " impossible (" + e.getClass().getSimpleName() + ")";
                        log.warn("{} : {}", erreur, e.getMessage());
                    }
                }
            }
        } catch (RuntimeException e) {
            erreur = "Annuaire des destinataires indisponible (" + e.getClass().getSimpleName() + ")";
            log.warn("{} : {}", erreur, e.getMessage());
        }
        boolean sans = sansDestinataire;
        boolean fini = complet;
        String derniereErreur = erreur;
        transaction.executeWithoutResult(s -> notifications.findById(travail.id()).ifPresent(n -> {
            if (sans) {
                n.marquerSansDestinataire();
            } else {
                n.enregistrerPasse(nouveaux, fini, derniereErreur, proprietes.courriel().tentativesMax(), maintenant);
            }
            notifications.save(n);
        }));
    }
}
