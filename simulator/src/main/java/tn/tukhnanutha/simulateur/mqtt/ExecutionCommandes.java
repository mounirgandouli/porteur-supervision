package tn.tukhnanutha.simulateur.mqtt;

import tn.tukhnanutha.simulateur.MoteurSimulation;

import java.time.Instant;
import java.util.function.BiConsumer;

/**
 * Ce que fait un Porteur virtuel quand il reçoit une commande (sans MQTT : testable directement).
 * <ol>
 *   <li>Porteur non simulé : ECHOUEE tout de suite.</li>
 *   <li>Porteur en panne réseau : aucune réponse (la commande expirera côté service, comme en vrai).</li>
 *   <li>Sinon ACCUSEE tout de suite, puis EXECUTEE ou ECHOUEE après la durée de l'opération.</li>
 * </ol>
 */
public class ExecutionCommandes {

    /** Planifie une tâche après un délai (exécuteur planifié en production, exécution immédiate dans les tests). */
    @FunctionalInterface
    public interface Planificateur {
        void apres(long delaiMs, Runnable tache);
    }

    private static final long DUREE_COURTE_MS = 500;

    private final MoteurSimulation moteur;
    private final Planificateur planificateur;
    private final long dureeRedemarrageMs;

    public ExecutionCommandes(MoteurSimulation moteur, Planificateur planificateur, long dureeRedemarrageMs) {
        this.moteur = moteur;
        this.planificateur = planificateur;
        this.dureeRedemarrageMs = dureeRedemarrageMs;
    }

    /** @param repondre envoie un accusé pour ce Porteur (code, accusé) */
    public void recevoir(String code, CommandeRecue commande, BiConsumer<String, AccuseCommande> repondre) {
        switch (moteur.joignabilite(code)) {
            case ABSENT -> repondre.accept(code, accuse(commande, "ECHOUEE", "Porteur non simulé"));
            case INJOIGNABLE -> {
                // panne réseau : la commande ne lui parvient pas
            }
            case JOIGNABLE -> {
                repondre.accept(code, accuse(commande, "ACCUSEE", "Commande reçue"));
                long duree = "REDEMARRER_COEUR".equals(commande.type()) ? dureeRedemarrageMs : DUREE_COURTE_MS;
                planificateur.apres(duree, () -> {
                    MoteurSimulation.ResultatCommande resultat =
                            moteur.executerCommande(code, commande.type(), commande.parametres());
                    repondre.accept(code, accuse(commande, resultat.reussie() ? "EXECUTEE" : "ECHOUEE", resultat.message()));
                });
            }
        }
    }

    private static AccuseCommande accuse(CommandeRecue commande, String statut, String message) {
        return new AccuseCommande(commande.commandeId(), statut, message, Instant.now());
    }
}
