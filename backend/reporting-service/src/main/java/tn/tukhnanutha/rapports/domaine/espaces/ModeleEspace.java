package tn.tukhnanutha.rapports.domaine.espaces;

import tn.tukhnanutha.rapports.domaine.Espace;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Contenu d'un espace filiale, identique pour les six espaces : l'écran et les rapports (PDF, Excel) le mettent en
 * forme sans connaître le métier. Vocabulaire simple dans les textes ; le technique va dans les « détails ».
 */
public final class ModeleEspace {

    private ModeleEspace() {
    }

    /** Couleur d'un Porteur sur la carte et dans la liste. */
    public enum Etat { OK, ATTENTION, PROBLEME, INACTIF }

    public enum Tendance { HAUSSE, BAISSE, STABLE, INCONNUE }

    /** Sens dans lequel l'évolution est une bonne nouvelle (NEUTRE : ni bon ni mauvais, ex. la température). */
    public enum Sens { HAUSSE, BAISSE, NEUTRE }

    /**
     * Chiffre clé.
     *
     * @param texte     valeur telle qu'affichée (« 25 sur 26 », « 97,6 % »)
     * @param precedent même chiffre sur la période précédente, null s'il n'a pas de sens (état instantané)
     * @param atteint   objectif atteint, null sans objectif
     */
    public record Chiffre(String cle, String libelle, Double valeur, String texte, String unite, Double precedent,
                          Tendance tendance, Sens sens, Double objectif, String objectifTexte, Boolean atteint,
                          String explication) {
    }

    public record PointCarte(String code, String ville, double latitude, double longitude, Etat etat, String libelle) {
    }

    public record Colonne(String cle, String libelle) {
    }

    public record Ligne(String code, String ville, Etat etat, Map<String, String> valeurs) {
    }

    public record Tableau(List<Colonne> colonnes, List<Ligne> lignes) {
    }

    public record Serie(String nom, List<Double> valeurs) {
    }

    public enum TypeGraphique { COURBES, BARRES }

    public record Graphique(String titre, TypeGraphique type, String unite, List<String> categories, List<Serie> series) {
    }

    /** Événement de la période (alerte, coupure, trou de données…), décrit simplement. */
    public record Incident(Instant debut, Instant fin, String code, String ville, String description, String gravite,
                           String duree, String etat) {
    }

    /** Section repliable (détails techniques, tableaux complets). */
    public record Detail(String titre, List<String> colonnes, List<List<String>> lignes) {
    }

    public record EspaceDto(
            String filiale,
            Espace espace,
            String titre,
            String periode,
            Instant debut,
            Instant fin,
            Instant genereLe,
            List<String> synthese,
            String recommandation,
            List<Chiffre> chiffres,
            List<PointCarte> carte,
            Tableau porteurs,
            List<Graphique> graphiques,
            List<Incident> incidents,
            List<Detail> details
    ) {
    }
}
