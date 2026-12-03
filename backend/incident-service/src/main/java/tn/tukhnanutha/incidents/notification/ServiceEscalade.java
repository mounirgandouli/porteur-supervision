package tn.tukhnanutha.incidents.notification;

import org.springframework.stereotype.Service;
import tn.tukhnanutha.incidents.service.Declenchement;
import tn.tukhnanutha.incidents.service.DiffusionIncidents;
import tn.tukhnanutha.incidents.service.IncidentService;

import java.util.List;

/**
 * Une passe d'escalade : déclenche les paliers échus (enregistrés dans les incidents), prévient les utilisateurs
 * connectés concernés par le WebSocket, puis envoie (ou reprend) les e-mails.
 */
@Service
public class ServiceEscalade {

    private final IncidentService incidents;
    private final DiffusionIncidents diffusion;
    private final ServiceCourriels courriels;

    public ServiceEscalade(IncidentService incidents, DiffusionIncidents diffusion, ServiceCourriels courriels) {
        this.incidents = incidents;
        this.diffusion = diffusion;
        this.courriels = courriels;
    }

    public void executer() {
        List<Declenchement> declenches = incidents.declencherEscalades();
        for (Declenchement d : declenches) {
            diffusion.notifier(d, RedactionCourriel.messageInterface(d.incident(), d.niveau()));
        }
        courriels.expedier();
    }
}
