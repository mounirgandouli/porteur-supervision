package tn.tukhnanutha.parc.dto;

import tn.tukhnanutha.parc.domaine.Porteur;
import tn.tukhnanutha.parc.domaine.StatutParc;
import tn.tukhnanutha.parc.domaine.TypePorteur;

import java.time.Instant;
import java.time.LocalDate;

/** @param supprimable true si la suppression définitive est autorisée (planifié, jamais connecté) */
public record PorteurDto(
        String code,
        TypePorteur type,
        String ville,
        double latitude,
        double longitude,
        StatutParc statut,
        LocalDate dateMiseEnServicePrevue,
        Instant miseEnServiceAt,
        String motifMaintenance,
        Instant retireAt,
        String motifRetrait,
        Instant creeAt,
        Instant modifieAt,
        boolean supprimable,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String motDePasseMqtt
) {
    @Override public String toString() { return "PorteurDto[code=" + code + ", secret masqué]"; }
    public PorteurDto avecMotDePasseMqtt(String secret) {
        return new PorteurDto(code, type, ville, latitude, longitude, statut, dateMiseEnServicePrevue,
            miseEnServiceAt, motifMaintenance, retireAt, motifRetrait, creeAt, modifieAt, supprimable, secret);
    }
    public static PorteurDto depuis(Porteur p) {
        return new PorteurDto(p.getCode(), p.getType(), p.getVille(), p.getLatitude(), p.getLongitude(),
                p.getStatut(), p.getDateMiseEnServicePrevue(), p.getMiseEnServiceAt(), p.getMotifMaintenance(),
                p.getRetireAt(), p.getMotifRetrait(), p.getCreeAt(), p.getModifieAt(), p.estSupprimable(), null);
    }
}
