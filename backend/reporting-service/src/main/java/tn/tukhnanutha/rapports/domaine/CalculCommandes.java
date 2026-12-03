package tn.tukhnanutha.rapports.domaine;

import tn.tukhnanutha.rapports.domaine.Donnees.CommandeInfo;

import java.util.List;
import java.util.Set;

/** Commandes à distance envoyées sur la période : taux de réussite par type. */
public final class CalculCommandes {

    private CalculCommandes() {
    }

    static final List<String> TYPES = List.of("REDEMARRER_COEUR", "MODE_ECONOMIE", "CHANGER_CONTENU_ECRAN");
    private static final Set<String> TERMINEES = Set.of("EXECUTEE", "ECHOUEE", "EXPIREE");

    /** @param tauxReussite EXECUTEE ÷ terminées (%), null si aucune n'est terminée */
    public record ParType(String type, int total, int executees, int echouees, int expirees, int enCours,
                          Double tauxReussite) {
    }

    public record Resultat(int total, int terminees, Double tauxReussite, List<ParType> parType) {
    }

    public static Resultat calculer(List<CommandeInfo> commandes) {
        List<ParType> parType = TYPES.stream().map(type -> {
            List<CommandeInfo> c = commandes.stream().filter(x -> type.equals(x.type())).toList();
            int executees = compter(c, "EXECUTEE"), echouees = compter(c, "ECHOUEE"), expirees = compter(c, "EXPIREE");
            int terminees = executees + echouees + expirees;
            return new ParType(type, c.size(), executees, echouees, expirees, c.size() - terminees,
                    Point.pourcentage(executees, terminees));
        }).toList();
        int terminees = (int) commandes.stream().filter(c -> TERMINEES.contains(c.statut())).count();
        return new Resultat(commandes.size(), terminees, Point.pourcentage(compter(commandes, "EXECUTEE"), terminees),
                parType);
    }

    private static int compter(List<CommandeInfo> commandes, String statut) {
        return (int) commandes.stream().filter(c -> statut.equals(c.statut())).count();
    }
}
