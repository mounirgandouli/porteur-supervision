package tn.tukhnanutha.utilisateurs.annuaire;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.Base64;
import java.util.Set;
import java.util.TreeSet;

/**
 * Droits que le compte de service « gestion-utilisateurs » doit porter dans son jeton pour appeler l'API
 * d'administration de Keycloak : les quatre rôles du client « realm-management » listés dans docs/securite.md.
 * <p>
 * Sans eux Keycloak répond 403 (le jeton est pourtant valide) et la page Utilisateurs reste sur « Chargement… ».
 * Cause rencontrée : une mise à jour du client avec un corps partiel supprime le compte de service et ses rôles.
 * Sans dépendance à Spring : la lecture des rôles se fait dans le jeton lui-même, sans appel supplémentaire ni effet de bord.
 */
public final class DroitsCompteDeService {

    public static final String CLIENT_RESSOURCE = "realm-management";
    public static final Set<String> REQUIS = Set.of("manage-users", "view-users", "query-users", "view-realm");

    private static final ObjectMapper JSON = new ObjectMapper();

    private DroitsCompteDeService() {
    }

    /**
     * @return les rôles requis que le jeton ne porte pas (vide : tout est en place), triés
     * @throws IllegalArgumentException si le jeton n'a pas la forme d'un JWT lisible
     */
    public static Set<String> manquants(String jetonJwt) {
        Set<String> presents = new TreeSet<>();
        JsonNode roles = charge(jetonJwt).path("resource_access").path(CLIENT_RESSOURCE).path("roles");
        roles.forEach(r -> presents.add(r.asText()));
        Set<String> manquants = new TreeSet<>(REQUIS);
        manquants.removeAll(presents);
        return manquants;
    }

    private static JsonNode charge(String jetonJwt) {
        if (jetonJwt == null) {
            throw new IllegalArgumentException("Jeton absent");
        }
        String[] morceaux = jetonJwt.split("\\.");
        if (morceaux.length < 2) {
            throw new IllegalArgumentException("Jeton illisible");
        }
        try {
            return JSON.readTree(Base64.getUrlDecoder().decode(morceaux[1]));
        } catch (IOException | IllegalArgumentException e) {
            throw new IllegalArgumentException("Jeton illisible", e);
        }
    }
}
