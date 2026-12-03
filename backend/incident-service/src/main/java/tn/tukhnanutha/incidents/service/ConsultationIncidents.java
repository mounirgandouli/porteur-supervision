package tn.tukhnanutha.incidents.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.tukhnanutha.incidents.depot.IncidentRepository;
import tn.tukhnanutha.incidents.domaine.PerimetreIncidents;
import tn.tukhnanutha.incidents.domaine.Priorite;
import tn.tukhnanutha.incidents.domaine.StatutIncident;
import tn.tukhnanutha.incidents.dto.Demandes;
import tn.tukhnanutha.incidents.dto.IncidentDto;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Lectures filtrées par périmètre : un incident hors périmètre est traité comme inexistant. */
@Service
@Transactional(readOnly = true)
public class ConsultationIncidents {

    private final IncidentRepository incidents;
    private final Clock horloge;

    public ConsultationIncidents(IncidentRepository incidents, Clock horloge) {
        this.incidents = incidents;
        this.horloge = horloge;
    }

    /** Les 500 incidents les plus récents visibles, du plus récent au plus ancien (filtrage en mémoire, v0.1). */
    public List<IncidentDto> lister(PerimetreIncidents perimetre, StatutIncident statut, Priorite priorite,
                                    String porteur, boolean actifsSeulement) {
        Instant maintenant = horloge.instant();
        return incidents.findTop500ByOrderByIdDesc().stream()
                .filter(i -> statut == null || i.getStatut() == statut)
                .filter(i -> priorite == null || i.getPriorite() == priorite)
                .filter(i -> porteur == null || porteur.isBlank() || i.getPorteurCode().equalsIgnoreCase(porteur.trim()))
                .filter(i -> !actifsSeulement || i.getStatut().estActif())
                .map(i -> ProjectionIncidents.projeter(IncidentDto.depuis(i, maintenant), perimetre))
                .flatMap(java.util.Optional::stream)
                .toList();
    }

    public IncidentDto detail(Long id, PerimetreIncidents perimetre) {
        return incidents.findById(id)
                .flatMap(i -> ProjectionIncidents.projeter(IncidentDto.depuis(i, horloge.instant()), perimetre))
                .orElseThrow(() -> new IncidentIntrouvableException(id));
    }

    public Demandes.Synthese synthese(PerimetreIncidents perimetre) {
        Instant maintenant = horloge.instant();
        List<IncidentDto> actifs = lister(perimetre, null, null, null, true);
        Map<Priorite, Long> parPriorite = new EnumMap<>(Priorite.class);
        for (Priorite p : Priorite.values()) {
            parPriorite.put(p, actifs.stream().filter(i -> i.priorite() == p).count());
        }
        return new Demandes.Synthese(actifs.size(),
                actifs.stream().filter(i -> i.statut() == StatutIncident.OUVERT).count(),
                actifs.stream().filter(i -> negatif(i.restantAcquittementS()) || negatif(i.restantResolutionS())).count(),
                actifs.stream().filter(IncidentDto::resolutionProposee).count(),
                parPriorite, maintenant);
    }

    private static boolean negatif(Long secondes) {
        return secondes != null && secondes < 0;
    }
}
