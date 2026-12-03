package tn.tukhnanutha.campagnes.kafka;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;

/**
 * Sous-ensembles des messages Kafka lus par le service Campagnes (contrats dupliqués, jamais partagés) :
 * {@code parc} (EvenementParc/FichePorteur), {@code mesures} (MesureDiffusee), {@code statuts} (ChangementStatut),
 * {@code alertes} (AlerteDto, dans une enveloppe {type, alerte} ou brute).
 */
public final class Messages {

    private Messages() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EvenementParc(String type, String porteurCode, FichePorteur porteur) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FichePorteur(String code, String type, String ville, String statut) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MesureRecue(String porteurCode, Instant recueA, String heureSimulee, int utilisateursWifi,
                              Boolean ecranActif, String contenuEcran, String type, String ville,
                              String statutParc) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ChangementStatut(String porteurCode, String nouveauStatut) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AlerteRecue(Long id, String porteurCode, String metrique, String statut) {
    }
}
