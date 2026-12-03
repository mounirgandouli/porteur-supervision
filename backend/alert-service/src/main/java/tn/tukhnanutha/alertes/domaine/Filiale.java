package tn.tukhnanutha.alertes.domaine;

import java.util.Arrays;
import java.util.Optional;

/** Filiales du groupe (attribut « filiale » des comptes RESPONSABLE_FILIALE dans Keycloak). */
public enum Filiale {
    /** Publicité : les écrans. */
    TPUB,
    /** Connectivité : débit Wi-Fi et liaison réseau. */
    AEROLINK,
    ANEO,
    /** Énergie solaire. */
    SPH_AIR,
    /** Énergie éolienne et stockage. */
    AXGEN,
    TPOT,
    TDC;

    public static Optional<Filiale> depuis(String valeur) {
        return Arrays.stream(values()).filter(f -> f.name().equalsIgnoreCase(valeur)).findFirst();
    }
}
