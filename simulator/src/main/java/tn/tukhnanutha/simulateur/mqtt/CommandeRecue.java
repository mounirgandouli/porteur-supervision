package tn.tukhnanutha.simulateur.mqtt;

import java.util.Map;

/**
 * Message du topic « porteurs/{code}/commandes » publié par le service Commandes
 * (record MessageCommande là-bas ; seuls ces champs sont lus).
 *
 * @param type REDEMARRER_COEUR, MODE_ECONOMIE ou CHANGER_CONTENU_ECRAN
 */
public record CommandeRecue(Long commandeId, String type, Map<String, Object> parametres) {
}
