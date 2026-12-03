package tn.tukhnanutha.commandes.dto;

import tn.tukhnanutha.commandes.domaine.StatutCommande;
import tn.tukhnanutha.commandes.domaine.TypeCommande;

import java.time.Instant;
import java.util.Map;

/** Commande telle qu'exposée par l'API, le WebSocket et le topic Kafka « commandes ». */
public record CommandeDto(
        Long id,
        String porteurCode,
        TypeCommande type,
        Map<String, Object> parametres,
        StatutCommande statut,
        String auteur,
        Instant creeLe,
        Instant dateEnvoi,
        Instant dateAccuse,
        Instant dateFin,
        String message
) {
}
