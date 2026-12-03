package tn.tukhnanutha.telemetrie.demo;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Réglages de la démonstration (préfixe « demo »).
 *
 * @param enabled              false : aucun endpoint, aucun abonné Kafka, aucun stockage des pannes simulées
 * @param maxCommandesGroupe   plafond de commandes (Porteurs ciblés x pannes) pour une demande groupée
 * @param periodeEnvoiSecondes durée réelle d'un « envoi » du simulateur (doit suivre simulateur.intervalle-ms)
 */
@ConfigurationProperties(prefix = "demo")
public record DemoProprietes(Boolean enabled, Integer maxCommandesGroupe, Integer periodeEnvoiSecondes) {

    public DemoProprietes {
        enabled = enabled == null || enabled;
        maxCommandesGroupe = maxCommandesGroupe == null ? 200 : maxCommandesGroupe;
        periodeEnvoiSecondes = periodeEnvoiSecondes == null ? 5 : periodeEnvoiSecondes;
        if (maxCommandesGroupe < 1 || periodeEnvoiSecondes < 1) {
            throw new IllegalArgumentException("demo.max-commandes-groupe et demo.periode-envoi-secondes doivent être positifs");
        }
    }
}
