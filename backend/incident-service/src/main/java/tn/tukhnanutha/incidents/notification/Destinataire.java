package tn.tukhnanutha.incidents.notification;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Personne à prévenir, telle que renvoyée par le service Utilisateurs (user-service : DestinataireDto, sous-ensemble).
 * Toute modification de ce contrat doit être faite des deux côtés.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Destinataire(String identifiant, String nom, String email, String role, String filiale) {
}
