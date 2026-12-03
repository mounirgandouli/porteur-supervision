package tn.tukhnanutha.interventions.kafka;

import tn.tukhnanutha.interventions.dto.InterventionDto;

/** Publication de chaque création ou changement sur le topic « interventions ». */
public interface PublicateurInterventions {

    /** Ne lève pas d'exception : une panne de Kafka ne doit pas bloquer le travail des techniciens. */
    void publier(InterventionDto intervention);
}
