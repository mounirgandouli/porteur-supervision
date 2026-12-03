package tn.tukhnanutha.commandes.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import tn.tukhnanutha.commandes.domaine.TypeCommande;

import java.util.Map;

/** Corps de POST /api/commandes, ex. {"porteurCode":"TN-SOU-001","type":"REDEMARRER_COEUR","parametres":{"coeur":"ECRAN"}}. */
public record DemandeCommande(
        @NotBlank(message = "Le code du Porteur est obligatoire") String porteurCode,
        @NotNull(message = "Le type de commande est obligatoire") TypeCommande type,
        Map<String, Object> parametres
) {
}
