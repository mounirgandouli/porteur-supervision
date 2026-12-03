package tn.tukhnanutha.campagnes.domaine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Détection des conflits (sans Spring) : deux campagnes se gênent sur un écran quand leurs périodes se recoupent,
 * que leurs créneaux se recoupent et que l'écran figure dans les deux listes. Seules les campagnes planifiées ou en
 * cours occupent leurs écrans ; des créneaux contigus (fin = début) ne sont pas un conflit.
 */
public final class DetecteurConflits {

    private DetecteurConflits() {
    }

    public static List<Conflit> detecter(Campagne.Candidat candidate, Collection<Campagne> autres) {
        List<Conflit> conflits = new ArrayList<>();
        for (Campagne autre : autres) {
            if (!autre.statut().occupeLesEcrans() || (candidate.id() != null && candidate.id().equals(autre.id()))) {
                continue;
            }
            if (!candidate.periode().chevauche(autre.periode())) {
                continue;
            }
            Set<String> communs = new TreeSet<>(candidate.ecrans());
            communs.retainAll(new HashSet<>(autre.ecransFiges()));
            if (communs.isEmpty()) {
                continue;
            }
            Set<String> creneaux = new TreeSet<>();
            for (Creneau a : candidate.creneaux()) {
                for (Creneau b : autre.creneaux()) {
                    if (a.chevauche(b)) {
                        creneaux.add(a.libelle().equals(b.libelle()) ? a.libelle() : a.libelle() + " / " + b.libelle());
                    }
                }
            }
            if (!creneaux.isEmpty()) {
                conflits.add(new Conflit(autre.id(), autre.titre(), List.copyOf(communs), List.copyOf(creneaux)));
            }
        }
        return conflits;
    }
}
