package tn.tukhnanutha.incidents.domaine;

import java.util.EnumMap;
import java.util.Map;

/** Délais SLA de chaque priorité (immuable ; « avec » renvoie une copie modifiée). */
public final class ConfigurationSla {

    private final Map<Priorite, DelaisSla> delais;

    private ConfigurationSla(Map<Priorite, DelaisSla> delais) {
        this.delais = delais;
    }

    /** Valeurs initiales : Critique 15 min / 4 h, Haute 30 min / 8 h, Moyenne 2 h / 24 h, Basse 8 h / 72 h. */
    public static ConfigurationSla parDefaut() {
        Map<Priorite, DelaisSla> m = new EnumMap<>(Priorite.class);
        m.put(Priorite.CRITIQUE, new DelaisSla(15, 4 * 60));
        m.put(Priorite.HAUTE, new DelaisSla(30, 8 * 60));
        m.put(Priorite.MOYENNE, new DelaisSla(2 * 60, 24 * 60));
        m.put(Priorite.BASSE, new DelaisSla(8 * 60, 72 * 60));
        return new ConfigurationSla(m);
    }

    public static ConfigurationSla depuis(Map<Priorite, DelaisSla> delais) {
        for (Priorite p : Priorite.values()) {
            if (delais.get(p) == null) {
                throw new IllegalArgumentException("Délais manquants pour la priorité " + p + ".");
            }
        }
        return new ConfigurationSla(new EnumMap<>(delais));
    }

    public DelaisSla delais(Priorite priorite) {
        return delais.get(priorite);
    }

    public ConfigurationSla avec(Priorite priorite, DelaisSla nouveaux) {
        Map<Priorite, DelaisSla> m = new EnumMap<>(delais);
        m.put(priorite, nouveaux);
        return new ConfigurationSla(m);
    }
}
