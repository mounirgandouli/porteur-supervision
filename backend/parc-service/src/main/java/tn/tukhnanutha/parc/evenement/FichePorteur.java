package tn.tukhnanutha.parc.evenement;

import tn.tukhnanutha.parc.domaine.Porteur;
import tn.tukhnanutha.parc.domaine.StatutParc;
import tn.tukhnanutha.parc.domaine.TypePorteur;

import java.time.Instant;
import java.time.LocalDate;

/**
 * État complet du Porteur après l'événement. Chaque événement porte la fiche entière :
 * un consommateur peut reconstruire le registre en relisant le topic, dans n'importe quel état de départ.
 */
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
    public static FichePorteur depuis(Porteur p) {
        return new FichePorteur(p.getCode(), p.getType(), p.getVille(), p.getLatitude(), p.getLongitude(),
                p.getStatut(), p.getDateMiseEnServicePrevue(), p.getMiseEnServiceAt());
    }
}
