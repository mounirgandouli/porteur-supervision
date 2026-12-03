package tn.tukhnanutha.incidents.domaine;

import java.util.Set;

/**
 * Incidents qu'un utilisateur a le droit de voir (sans dépendance à Spring) :
 * <ul>
 *   <li>TOUT : ADMIN, OPERATEUR, DIRECTION et le responsable de la filiale TPOT ;</li>
 *   <li>filiale : les incidents ayant au moins une alerte dont la métrique est de sa filiale, et seulement ces alertes ;</li>
 *   <li>technicien : les incidents liés à une de ses interventions, avec les motifs mais sans identifiants d'alerte ;</li>
 *   <li>AUCUNE : rien.</li>
 * </ul>
 */
public final class PerimetreIncidents {

    private enum Genre { TOUT, AUCUNE, FILIALE, TECHNICIEN }

    public static final PerimetreIncidents TOUT = new PerimetreIncidents(Genre.TOUT, null, null);
    public static final PerimetreIncidents AUCUNE = new PerimetreIncidents(Genre.AUCUNE, null, null);

    private final Genre genre;
    private final Set<String> metriques;
    private final String technicien;

    private PerimetreIncidents(Genre genre, Set<String> metriques, String technicien) {
        this.genre = genre;
        this.metriques = metriques;
        this.technicien = technicien;
    }

    public static PerimetreIncidents filiale(Filiale filiale) {
        return filiale.voitTout() ? TOUT : new PerimetreIncidents(Genre.FILIALE, filiale.metriques(), null);
    }

    public static PerimetreIncidents technicien(String login) {
        return login == null || login.isBlank() ? AUCUNE : new PerimetreIncidents(Genre.TECHNICIEN, null, login);
    }

    public boolean estComplet() {
        return genre == Genre.TOUT;
    }

    /** L'incident, décrit par les métriques de ses alertes et les techniciens de ses interventions, est visible. */
    public boolean voit(Set<String> metriquesIncident, Set<String> techniciensIncident) {
        return switch (genre) {
            case TOUT -> true;
            case AUCUNE -> false;
            case FILIALE -> metriquesIncident.stream().anyMatch(metriques::contains);
            case TECHNICIEN -> techniciensIncident.contains(technicien);
        };
    }

    public boolean metriqueVisible(String metrique) {
        return switch (genre) {
            case TOUT, TECHNICIEN -> true;
            case AUCUNE -> false;
            case FILIALE -> metrique != null && metriques.contains(metrique);
        };
    }

    /** Un technicien ne reçoit ni les identifiants des alertes ni leur gestion : seulement les motifs. */
    public boolean masqueIdentifiants() {
        return genre == Genre.TECHNICIEN;
    }

    /** Un responsable de filiale ne doit lire aucun texte d'alerte d'une autre filiale (chronologie comprise). */
    public boolean masqueTextesAlertes() {
        return genre == Genre.FILIALE;
    }
}
