package tn.tukhnanutha.commandes.mqtt;

import java.time.Instant;
import java.util.Map;

/**
 * Message publié sur « porteurs/{code}/commandes » (QoS 1).
 * Côté simulateur : record CommandeRecue (mêmes noms de champs).
 */
public record MessageCommande(Long commandeId, String type, Map<String, Object> parametres, Instant horodatage) {
}
