package tn.tukhnanutha.telemetrie.parc;

import tn.tukhnanutha.telemetrie.domaine.StatutParc;
import tn.tukhnanutha.telemetrie.domaine.TypePorteur;

import java.time.Instant;
import java.time.LocalDate;

/** État complet du Porteur après un événement du parc (même contrat que dans le service Parc). */
public record FichePorteur(
        String code,
        TypePorteur type,
        String ville,
        double latitude,
        double longitude,
        StatutParc statut,
        LocalDate dateMiseEnServicePrevue,
        Instant miseEnServiceAt
) {
}
