package tn.tukhnanutha.telemetrie.demo;

import java.time.Instant;

/** Contrat du topic simulateur « pannes », également consommé par BF8. */
public record EvenementPanneSimulee(String porteurCode, String panne, Etat etat, Instant horodatage,
                                    String heureSimulee, double batteriePct) {
    public enum Etat { DEBUT, FIN }
}
