package tn.tukhnanutha.telemetrie.demo;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import tn.tukhnanutha.telemetrie.domaine.TypePorteur;

import java.util.List;

/** Corps de POST /api/demo/pannes/groupe ; plusieurs entrées permettent de combiner des pannes. */
public record DemandePannesGroupe(
        @NotNull PorteePannes portee,
        String ville,
        TypePorteur type,
        @NotEmpty List<@NotNull PanneSimulee> pannes,
        SeveritePanne severite,
        @Min(1) @Max(720) Integer dureeTicks
) {
    @AssertTrue(message = "ville/type requis selon la portée ; AUCUNE ne peut pas être combinée à une panne")
    public boolean filtresCoherents() {
        boolean filtreOk = portee == null || switch (portee) {
            case PARC -> true;
            case VILLE -> ville != null && !ville.isBlank();
            case TYPE -> type != null;
        };
        return filtreOk && (pannes == null || !pannes.contains(PanneSimulee.AUCUNE) || pannes.size() == 1);
    }

    public int dureeEffective() { return dureeTicks == null ? DemandePanne.DUREE_PAR_DEFAUT : dureeTicks; }
    public SeveritePanne severiteEffective() { return severite == null ? SeveritePanne.CRITIQUE : severite; }
}
