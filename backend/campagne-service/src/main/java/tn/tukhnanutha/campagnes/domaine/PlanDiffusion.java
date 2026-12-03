package tn.tukhnanutha.campagnes.domaine;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.Optional;

/** Contenu voulu sur un écran à un instant donné (fonction pure). */
public final class PlanDiffusion {

    /** Contenu affiché hors campagne : celui que le simulateur publie par défaut. */
    public static final String CONTENU_PAR_DEFAUT = "campagne-standard";

    private PlanDiffusion() {
    }

    public static String contenuId(long campagneId) {
        return "camp-" + campagneId;
    }

    /**
     * Campagne en cours dont la liste figée contient l'écran, dont la période contient le jour réel et dont un
     * créneau contient l'heure de diffusion. En cas d'incohérence, la plus anciennement validée l'emporte.
     */
    public static Optional<Campagne> campagneAttendue(String ecran, LocalDate jourReel, LocalTime heureDiffusion,
                                                      Collection<Campagne> campagnes) {
        return campagnes.stream()
                .filter(c -> c.statut() == StatutCampagne.EN_COURS)
                .filter(c -> c.ecransFiges().contains(ecran))
                .filter(c -> c.periode().contient(jourReel))
                .filter(c -> c.creneaux().stream().anyMatch(cr -> cr.contient(heureDiffusion)))
                .min(Comparator.comparing(Campagne::valideeLe, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Campagne::id, Comparator.nullsLast(Comparator.naturalOrder())));
    }

    public static String contenuAttendu(String ecran, LocalDate jourReel, LocalTime heureDiffusion,
                                        Collection<Campagne> campagnes) {
        return campagneAttendue(ecran, jourReel, heureDiffusion, campagnes)
                .map(c -> contenuId(c.id()))
                .orElse(CONTENU_PAR_DEFAUT);
    }
}
