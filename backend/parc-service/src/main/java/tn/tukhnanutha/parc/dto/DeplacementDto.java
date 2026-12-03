package tn.tukhnanutha.parc.dto;

import tn.tukhnanutha.parc.domaine.Deplacement;

import java.time.Instant;

public record DeplacementDto(
        Long id,
        String ancienneVille,
        double ancienneLatitude,
        double ancienneLongitude,
        String nouvelleVille,
        double nouvelleLatitude,
        double nouvelleLongitude,
        String motif,
        Instant effectueAt
) {
    public static DeplacementDto depuis(Deplacement d) {
        return new DeplacementDto(d.getId(), d.getAncienneVille(), d.getAncienneLatitude(), d.getAncienneLongitude(),
                d.getNouvelleVille(), d.getNouvelleLatitude(), d.getNouvelleLongitude(), d.getMotif(), d.getEffectueAt());
    }
}
