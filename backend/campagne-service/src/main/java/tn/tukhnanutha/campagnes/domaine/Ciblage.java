package tn.tukhnanutha.campagnes.domaine;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Ciblage d'une campagne : union des Porteurs des villes, des types (A, B, C) et de la liste de codes. Un type D (sans
 * écran) n'est jamais retenu. La résolution est faite UNE fois, à la validation, et la liste d'écrans est figée.
 */
public record Ciblage(Set<String> villes, Set<TypePorteur> types, Set<String> porteurs) {

    public Ciblage {
        villes = villes == null ? Set.of() : normaliser(villes, false);
        porteurs = porteurs == null ? Set.of() : normaliser(porteurs, true);
        types = types == null ? Set.of() : Set.copyOf(types);
        if (types.contains(TypePorteur.D)) {
            throw new DonneesInvalidesException("Le type D n'a pas d'écran : il ne peut pas être ciblé");
        }
    }

    private static Set<String> normaliser(Collection<String> valeurs, boolean majuscules) {
        Set<String> r = new TreeSet<>();
        for (String v : valeurs) {
            if (v != null && !v.isBlank()) {
                r.add(majuscules ? v.trim().toUpperCase(Locale.ROOT) : v.trim());
            }
        }
        return Set.copyOf(r);
    }

    public boolean vide() {
        return villes.isEmpty() && types.isEmpty() && porteurs.isEmpty();
    }

    /** Écrans du registre qui correspondent (hors type D et hors RETIRE), triés par code. */
    public List<EcranParc> resoudre(Collection<EcranParc> registre) {
        return registre.stream()
                .filter(p -> p.type().avecEcran() && !p.retire())
                .filter(p -> villes.stream().anyMatch(v -> v.equalsIgnoreCase(p.ville()))
                        || types.contains(p.type())
                        || porteurs.contains(p.code().toUpperCase(Locale.ROOT)))
                .sorted(Comparator.comparing(EcranParc::code))
                .toList();
    }
}
