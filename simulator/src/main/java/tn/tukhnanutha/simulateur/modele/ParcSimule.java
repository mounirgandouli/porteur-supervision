package tn.tukhnanutha.simulateur.modele;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Ensemble des Porteurs virtuels, aligné sur le registre du service Parc.
 * Sans dépendance à Spring. Thread-safe : la synchronisation et le tick peuvent se croiser.
 */
public class ParcSimule {

    private static final double BATTERIE_INITIALE_MIN_PCT = 55;
    private static final double BATTERIE_INITIALE_ECART_PCT = 40;

    /** Trié par code pour un ordre de simulation stable. */
    private final Map<String, PorteurVirtuel> porteurs = new TreeMap<>();

    public record Bilan(int ajoutes, int retires, int modifies) {
        public boolean aChange() {
            return ajoutes + retires + modifies > 0;
        }
    }

    public synchronized Bilan synchroniser(List<FichePorteur> fiches, Random r) {
        Map<String, FichePorteur> simules = fiches.stream()
                .filter(FichePorteur::estSimule)
                .collect(Collectors.toMap(FichePorteur::code, Function.identity(), (a, b) -> b, TreeMap::new));

        int retires = 0;
        for (String code : new ArrayList<>(porteurs.keySet())) {
            if (!simules.containsKey(code)) {
                porteurs.remove(code);
                retires++;
            }
        }

        int ajoutes = 0;
        int modifies = 0;
        for (FichePorteur fiche : simules.values()) {
            PorteurVirtuel existant = porteurs.get(fiche.code());
            if (existant == null) {
                double batterie = BATTERIE_INITIALE_MIN_PCT + r.nextDouble() * BATTERIE_INITIALE_ECART_PCT;
                porteurs.put(fiche.code(), creer(fiche, batterie, r));
                ajoutes++;
            } else if (existant.type() != fiche.type()) {
                // Le type fixe batterie, panneaux et écran : on reconstruit en gardant le niveau de charge.
                porteurs.put(fiche.code(), creer(fiche, existant.batteriePct(), r));
                modifies++;
            } else if (!existant.ville().equals(fiche.ville())
                    || existant.latitude() != fiche.latitude() || existant.longitude() != fiche.longitude()) {
                existant.deplacer(fiche.ville(), fiche.latitude(), fiche.longitude());
                modifies++;
            }
        }
        return new Bilan(ajoutes, retires, modifies);
    }

    public synchronized List<PorteurVirtuel> porteurs() {
        return List.copyOf(porteurs.values());
    }

    /** Le Porteur simulé portant ce code, ou null. */
    public synchronized PorteurVirtuel trouver(String code) {
        return porteurs.get(code);
    }

    public synchronized int taille() {
        return porteurs.size();
    }

    private static PorteurVirtuel creer(FichePorteur fiche, double batteriePct, Random r) {
        return new PorteurVirtuel(fiche.code(), fiche.type(), fiche.ville(), fiche.latitude(), fiche.longitude(),
                batteriePct, r);
    }
}
