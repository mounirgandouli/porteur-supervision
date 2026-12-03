package tn.tukhnanutha.incidents.kafka;

import tn.tukhnanutha.incidents.dto.IncidentDto;

/** Publication de chaque création ou changement d'incident sur le topic « incidents ». */
public interface PublicateurIncidents {

    /** Ne lève pas d'exception : une panne de Kafka ne doit pas bloquer le traitement des incidents. */
    void publier(IncidentDto incident);
}
