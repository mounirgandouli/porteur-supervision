package tn.tukhnanutha.campagnes.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;

/** Accès de test à la lecture (privée au paquet) des alertes. */
public final class AbonnesCampagnesAcces {

    private AbonnesCampagnesAcces() {
    }

    public static Messages.AlerteRecue lireAlerte(String charge, ObjectMapper json) throws Exception {
        return AbonnesCampagnes.lireAlerte(charge, json);
    }
}
