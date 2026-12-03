package tn.tukhnanutha.simulateur.parc;

import tn.tukhnanutha.simulateur.modele.TypePorteur;

import java.time.LocalDate;

/** Corps de POST /api/parc/porteurs, utilisé pour créer le jeu de données initial. */
public record NouveauPorteur(
        String code,
        TypePorteur type,
        String ville,
        double latitude,
        double longitude,
        LocalDate dateMiseEnServicePrevue
) {
}
