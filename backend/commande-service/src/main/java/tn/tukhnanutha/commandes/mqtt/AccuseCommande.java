package tn.tukhnanutha.commandes.mqtt;

import java.time.Instant;

/**
 * Réponse d'un Porteur sur « porteurs/{code}/commandes/ack » (même record dans le simulateur).
 *
 * @param statut ACCUSEE à la réception, puis EXECUTEE ou ECHOUEE
 */
public record AccuseCommande(Long commandeId, String statut, String message, Instant horodatage) {
}
