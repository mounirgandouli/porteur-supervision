package tn.tukhnanutha.simulateur.mqtt;

import java.time.Instant;

/**
 * Réponse du Porteur sur « porteurs/{code}/commandes/ack » (même contrat que le record AccuseCommande
 * du service Commandes).
 *
 * @param statut ACCUSEE à la réception, puis EXECUTEE ou ECHOUEE
 */
public record AccuseCommande(Long commandeId, String statut, String message, Instant horodatage) {
}
