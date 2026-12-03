package tn.tukhnanutha.utilisateurs.annuaire;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import tn.tukhnanutha.utilisateurs.domaine.Compte;
import tn.tukhnanutha.utilisateurs.domaine.Filiale;
import tn.tukhnanutha.utilisateurs.domaine.OperationRefuseeException;
import tn.tukhnanutha.utilisateurs.domaine.RoleMetier;

import java.net.URI;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Annuaire sur l'API REST d'administration de Keycloak (realm tukhnanutha), appelée avec le jeton du compte
 * de service « gestion-utilisateurs ». Les représentations Keycloak sont manipulées en Map pour renvoyer
 * intactes, lors d'une mise à jour, les propriétés que ce service ne connaît pas.
 */
@Component
public class AnnuaireKeycloak implements Annuaire {

    private static final ParameterizedTypeReference<List<Map<String, Object>>> LISTE = new ParameterizedTypeReference<>() {
    };
    private static final ParameterizedTypeReference<Map<String, Object>> OBJET = new ParameterizedTypeReference<>() {
    };
    private static final String PREFIXE_COMPTE_DE_SERVICE = "service-account-";
    private static final int MAX = 1000;
    private static final Set<String> ROLES_METIER = Arrays.stream(RoleMetier.values()).map(Enum::name)
            .collect(Collectors.toSet());

    private final RestClient http;

    public AnnuaireKeycloak(RestClient.Builder builder, AnnuaireProperties proprietes, FournisseurJeton jetons) {
        this.http = builder
                .baseUrl(proprietes.url() + "/admin/realms/" + proprietes.realm())
                .requestInterceptor((requete, corps, execution) -> {
                    requete.getHeaders().setBearerAuth(jetons.jeton());
                    var reponse = execution.execute(requete, corps);
                    // 401 : jeton expiré. 403 : jeton émis sans les rôles requis ; une fois les rôles rétablis dans Keycloak,
                    // il faut un jeton neuf (sinon l'ancien, sans rôles, resterait en cache jusqu'à son expiration).
                    if (reponse.getStatusCode() == HttpStatus.UNAUTHORIZED || reponse.getStatusCode() == HttpStatus.FORBIDDEN) {
                        jetons.invalider();
                    }
                    return reponse;
                })
                .build();
    }

    @Override
    public List<Compte> lister() {
        // Un appel par rôle métier plutôt qu'un par compte.
        Map<String, RoleMetier> roleParCompte = new HashMap<>();
        for (RoleMetier role : RoleMetier.values()) {
            List<Map<String, Object>> membres = http.get()
                    .uri("/roles/{role}/users?max={max}&briefRepresentation=true", role.name(), MAX)
                    .retrieve().body(LISTE);
            membres.forEach(m -> roleParCompte.putIfAbsent((String) m.get("id"), role));
        }
        List<Map<String, Object>> utilisateurs = http.get()
                .uri("/users?max={max}&briefRepresentation=false", MAX)
                .retrieve().body(LISTE);
        return utilisateurs.stream()
                .filter(u -> !String.valueOf(u.get("username")).startsWith(PREFIXE_COMPTE_DE_SERVICE))
                .map(u -> versCompte(u, roleParCompte.get((String) u.get("id"))))
                .toList();
    }

    @Override
    public Optional<Compte> trouver(String id) {
        try {
            Map<String, Object> utilisateur = lireUtilisateur(id);
            return Optional.of(versCompte(utilisateur, roleMetierDe(rolesDuCompte(id))));
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        }
    }

    @Override
    public String creer(String identifiant, String prenom, String nom, String email, RoleMetier role, Filiale filiale,
                        String motDePasseTemporaire) {
        Map<String, Object> representation = new LinkedHashMap<>();
        representation.put("username", identifiant);
        representation.put("firstName", prenom);
        representation.put("lastName", nom);
        representation.put("email", email);
        representation.put("emailVerified", true);
        representation.put("enabled", true);
        representation.put("attributes", filiale == null ? Map.of() : Map.of("filiale", List.of(filiale.name())));
        representation.put("credentials", List.of(motDePasse(motDePasseTemporaire)));
        URI emplacement;
        try {
            emplacement = http.post().uri("/users").contentType(MediaType.APPLICATION_JSON).body(representation)
                    .retrieve().toBodilessEntity().getHeaders().getLocation();
        } catch (HttpClientErrorException.Conflict e) {
            throw new OperationRefuseeException("L'identifiant ou l'email est déjà utilisé");
        }
        if (emplacement == null) {
            throw new IllegalStateException("Keycloak n'a pas renvoyé l'adresse du compte créé");
        }
        String chemin = emplacement.getPath();
        String id = chemin.substring(chemin.lastIndexOf('/') + 1);
        ajouterRole(id, role);
        return id;
    }

    @Override
    public void changerRole(String id, RoleMetier role, Filiale filiale) {
        List<Map<String, Object>> aRetirer = rolesDuCompte(id).stream()
                .filter(r -> ROLES_METIER.contains((String) r.get("name")) && !role.name().equals(r.get("name")))
                .toList();
        if (!aRetirer.isEmpty()) {
            http.method(HttpMethod.DELETE).uri("/users/{id}/role-mappings/realm", id)
                    .contentType(MediaType.APPLICATION_JSON).body(aRetirer).retrieve().toBodilessEntity();
        }
        ajouterRole(id, role);

        Map<String, Object> utilisateur = lireUtilisateur(id);
        @SuppressWarnings("unchecked")
        Map<String, Object> attributs = new HashMap<>((Map<String, Object>) utilisateur.getOrDefault("attributes", Map.of()));
        if (filiale == null) {
            attributs.remove("filiale");
        } else {
            attributs.put("filiale", List.of(filiale.name()));
        }
        utilisateur.put("attributes", attributs);
        ecrireUtilisateur(id, utilisateur);
    }

    @Override
    public void activer(String id, boolean actif) {
        Map<String, Object> utilisateur = lireUtilisateur(id);
        utilisateur.put("enabled", actif);
        ecrireUtilisateur(id, utilisateur);
    }

    @Override
    public void definirMotDePasseTemporaire(String id, String motDePasse) {
        http.put().uri("/users/{id}/reset-password", id).contentType(MediaType.APPLICATION_JSON)
                .body(motDePasse(motDePasse)).retrieve().toBodilessEntity();
    }

    /** temporary=true : Keycloak impose de le changer à la prochaine connexion. */
    private static Map<String, Object> motDePasse(String valeur) {
        return Map.of("type", "password", "value", valeur, "temporary", true);
    }

    private void ajouterRole(String id, RoleMetier role) {
        Map<String, Object> representation = http.get().uri("/roles/{role}", role.name()).retrieve().body(OBJET);
        http.post().uri("/users/{id}/role-mappings/realm", id).contentType(MediaType.APPLICATION_JSON)
                .body(List.of(representation)).retrieve().toBodilessEntity();
    }

    private List<Map<String, Object>> rolesDuCompte(String id) {
        List<Map<String, Object>> roles = http.get().uri("/users/{id}/role-mappings/realm", id).retrieve().body(LISTE);
        return roles == null ? List.of() : roles;
    }

    private Map<String, Object> lireUtilisateur(String id) {
        return new LinkedHashMap<>(http.get().uri("/users/{id}", id).retrieve().body(OBJET));
    }

    private void ecrireUtilisateur(String id, Map<String, Object> utilisateur) {
        http.put().uri("/users/{id}", id).contentType(MediaType.APPLICATION_JSON).body(utilisateur)
                .retrieve().toBodilessEntity();
    }

    private static RoleMetier roleMetierDe(List<Map<String, Object>> roles) {
        Set<String> noms = roles.stream().map(r -> (String) r.get("name")).collect(Collectors.toSet());
        return Arrays.stream(RoleMetier.values()).filter(r -> noms.contains(r.name())).findFirst().orElse(null);
    }

    @SuppressWarnings("unchecked")
    private static Compte versCompte(Map<String, Object> u, RoleMetier role) {
        Map<String, Object> attributs = (Map<String, Object>) u.getOrDefault("attributes", Map.of());
        Filiale filiale = attributs.get("filiale") instanceof List<?> valeurs && !valeurs.isEmpty()
                ? Arrays.stream(Filiale.values()).filter(f -> f.name().equals(valeurs.get(0))).findFirst().orElse(null)
                : null;
        Object cree = u.get("createdTimestamp");
        return new Compte((String) u.get("id"), (String) u.get("username"), (String) u.get("firstName"),
                (String) u.get("lastName"), (String) u.get("email"), Boolean.TRUE.equals(u.get("enabled")), role,
                filiale, cree instanceof Number n ? Instant.ofEpochMilli(n.longValue()) : null);
    }
}
