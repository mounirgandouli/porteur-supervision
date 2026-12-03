package tn.tukhnanutha.incidents.domaine;

import java.time.Instant;

/** Aides de test : alertes et incidents prêts à l'emploi. */
final class Fabrique {

    static final Instant T0 = Instant.parse("2026-11-04T10:00:00Z");
    static final ConfigurationSla SLA = ConfigurationSla.parDefaut();
    private static long sequence = 100;

    private Fabrique() {
    }

    static AlerteIncident alerte(String metrique, Severite severite, Instant ouverteLe) {
        return new AlerteIncident(++sequence, "Règle " + metrique, metrique, severite, TypeAlerte.REGLE,
                StatutAlerte.OUVERTE, "Alerte " + metrique, ouverteLe, null);
    }

    static AlerteIncident preventive(String metrique, Instant ouverteLe) {
        return new AlerteIncident(++sequence, "Prédiction", metrique, Severite.MINEURE, TypeAlerte.PREDICTION,
                StatutAlerte.OUVERTE, "Prévision " + metrique, ouverteLe, null);
    }

    /** Même alerte (même numéro), avec un autre statut. */
    static AlerteIncident avecStatut(AlerteIncident a, StatutAlerte statut, Instant resolueLe) {
        return new AlerteIncident(a.getAlerteId(), a.getRegleNom(), a.getMetrique(), a.getSeverite(), a.getType(),
                statut, a.getMessage(), a.getOuverteLe(), resolueLe);
    }

    static Incident ouvrirSur(AlerteIncident a) {
        return Incident.ouvrir("TN-SOU-001", a, a.getOuverteLe(), SLA);
    }

    static Incident ouvrirCritique() {
        return ouvrirSur(alerte("BATTERIE_PCT", Severite.CRITIQUE, T0));
    }
}
