package tn.tukhnanutha.campagnes.kafka;

import tn.tukhnanutha.campagnes.domaine.CauseInterruption;

import java.time.Instant;

/**
 * Événements du service Campagnes lus par le service Incidents (topic {@code campagnes}, clé = code du Porteur) :
 * seule une extinction d'écran pendant une campagne en cours (ECRAN_ETEINT, PANNE) est publiée.
 */
public interface PublicateurCampagnes {

    /**
     * @param interruptionId identifiant stable de l'interruption (doublons ignorés côté Incidents)
     */
    record EvenementInterruption(String type, long interruptionId, String porteurCode, long campagneId,
                                 String campagneTitre, String annonceur, CauseInterruption cause, Instant debut,
                                 Instant fin) {
        public static final String DEBUT = "INTERRUPTION_DEBUT";
        public static final String FIN = "INTERRUPTION_FIN";
    }

    void publier(EvenementInterruption evenement);
}
