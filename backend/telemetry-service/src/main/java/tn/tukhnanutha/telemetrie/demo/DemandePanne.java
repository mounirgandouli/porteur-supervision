package tn.tukhnanutha.telemetrie.demo;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Corps de POST /api/demo/pannes. */
public record DemandePanne(
        @NotBlank(message = "le code du Porteur est obligatoire")
        String porteurCode,
        @NotNull(message = "la panne est obligatoire (BATTERIE, ECRAN, RESEAU, CAPTEURS_METEO, DEGRADATION_BATTERIE ou AUCUNE)")
        PanneSimulee panne,
        @Min(value = 1, message = "la durée doit faire au moins 1 envoi")
        @Max(value = 720, message = "la durée fait au plus 720 envois (1 h)")
        Integer dureeTicks,
        SeveritePanne severite
) {
    public static final int DUREE_PAR_DEFAUT = 20;
    public static final int DUREE_MAX = 720;

    public DemandePanne(String porteurCode, PanneSimulee panne, Integer dureeTicks) {
        this(porteurCode, panne, dureeTicks, SeveritePanne.CRITIQUE);
    }

    public int dureeEffective() {
        return dureeTicks == null ? DUREE_PAR_DEFAUT : dureeTicks;
    }

    public SeveritePanne severiteEffective() {
        return severite == null ? SeveritePanne.CRITIQUE : severite;
    }
}
