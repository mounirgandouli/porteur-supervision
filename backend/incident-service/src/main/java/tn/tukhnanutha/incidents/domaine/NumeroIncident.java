package tn.tukhnanutha.incidents.domaine;

/** Numéro lisible d'un incident : INC-0042 (au-delà de 9999, tous les chiffres : INC-10000). */
public final class NumeroIncident {

    private NumeroIncident() {
    }

    public static String formater(long sequence) {
        if (sequence < 1) {
            throw new IllegalArgumentException("La séquence d'un incident commence à 1.");
        }
        return String.format("INC-%04d", sequence);
    }
}
