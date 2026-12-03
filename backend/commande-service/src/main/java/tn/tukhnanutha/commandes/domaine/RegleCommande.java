package tn.tukhnanutha.commandes.domaine;

import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Règles d'envoi d'une commande (sans Spring) : paramètres attendus, puis état et type du Porteur. */
public final class RegleCommande {

    private static final Pattern CONTENU = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    private RegleCommande() {
    }

    /**
     * Vérifie et normalise les paramètres (ex. « coeur » en majuscules, « actif » en booléen).
     *
     * @throws ParametresInvalidesException paramètre absent, inconnu ou mal formé
     */
    public static Map<String, Object> parametres(TypeCommande type, Map<String, Object> bruts) {
        Map<String, Object> p = bruts == null ? Map.of() : bruts;
        return switch (type) {
            case REDEMARRER_COEUR -> {
                seulement(p, "coeur");
                Object coeur = p.get("coeur");
                try {
                    yield Map.of("coeur", CoeurPorteur.valueOf(String.valueOf(coeur).toUpperCase()).name());
                } catch (IllegalArgumentException e) {
                    throw new ParametresInvalidesException("Cœur à redémarrer attendu : ECRAN, ROUTEUR ou CAPTEURS");
                }
            }
            case MODE_ECONOMIE -> {
                seulement(p, "actif");
                if (!(p.get("actif") instanceof Boolean actif)) {
                    throw new ParametresInvalidesException("Paramètre « actif » attendu : true ou false");
                }
                yield Map.of("actif", actif);
            }
            case CHANGER_CONTENU_ECRAN -> {
                seulement(p, "contenuId");
                Object contenu = p.get("contenuId");
                if (!(contenu instanceof String id) || !CONTENU.matcher(id).matches()) {
                    throw new ParametresInvalidesException(
                            "Identifiant de contenu attendu : 1 à 64 caractères parmi lettres, chiffres, « . », « _ », « - »");
                }
                yield Map.of("contenuId", id);
            }
        };
    }

    /**
     * Refuse une commande à un Porteur retiré, en maintenance ou hors ligne, ou qui ne s'applique pas à son type.
     *
     * @throws OperationRefuseeException avec le motif affiché à l'utilisateur
     */
    public static void verifierApplicable(TypeCommande type, Map<String, Object> parametres, EtatPorteur porteur) {
        String code = porteur.code();
        switch (String.valueOf(porteur.statutParc())) {
            case "RETIRE" -> throw new OperationRefuseeException("Le Porteur " + code + " est retiré du parc");
            case "EN_MAINTENANCE" -> throw new OperationRefuseeException("Le Porteur " + code + " est en maintenance");
            default -> {
            }
        }
        if ("HORS_LIGNE".equals(porteur.statut())) {
            throw new OperationRefuseeException("Le Porteur " + code + " est hors ligne : il ne recevrait pas la commande");
        }
        boolean viseLEcran = type == TypeCommande.CHANGER_CONTENU_ECRAN
                || (type == TypeCommande.REDEMARRER_COEUR && "ECRAN".equals(parametres.get("coeur")));
        if (viseLEcran && !porteur.avecEcran()) {
            throw new OperationRefuseeException("Le Porteur " + code + " est de type " + porteur.type()
                    + " : il n'a pas d'écran");
        }
    }

    private static void seulement(Map<String, Object> p, String attendu) {
        if (!p.containsKey(attendu)) {
            throw new ParametresInvalidesException("Paramètre « " + attendu + " » manquant");
        }
        if (!Set.of(attendu).containsAll(p.keySet())) {
            throw new ParametresInvalidesException("Seul le paramètre « " + attendu + " » est attendu");
        }
    }
}
