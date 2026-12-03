package tn.tukhnanutha.rapports.domaine.espaces;

import tn.tukhnanutha.rapports.domaine.espaces.ModeleEspace.EspaceDto;

/** Point d'entrée : l'espace d'une filiale, construit d'après son métier. */
public final class Espaces {

    private Espaces() {
    }

    public static EspaceDto construire(Contexte c) {
        return switch (c.filiale().espace()) {
            case ECRANS -> EspaceEcrans.construire(c);
            case RESEAU -> EspaceReseau.construire(c);
            case ENERGIE -> EspaceEnergie.construire(c);
            case METEO -> EspaceMeteo.construire(c);
            case DONNEES -> EspaceDonnees.construire(c);
            case OPERATIONS -> EspaceOperations.construire(c);
        };
    }
}
