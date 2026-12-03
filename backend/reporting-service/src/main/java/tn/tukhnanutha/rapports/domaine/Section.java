package tn.tukhnanutha.rapports.domaine;

/** Sections du tableau de bord ; un responsable de filiale n'en voit qu'une partie (PerimetreRapports). */
public enum Section {
    /** % du temps EN_SERVICE (statut technique), hors maintenance ; part DÉGRADÉ. */
    DISPONIBILITE,
    /** % du temps en service sans être HORS_LIGNE (liaison réseau). */
    DISPONIBILITE_RESEAU,
    /** % des mesures avec l'écran allumé (types A, B, C). */
    DISPONIBILITE_ECRANS,
    ENERGIE,
    ALERTES,
    COMMANDES,
    INTERVENTIONS,
    /** Incidents et respect des SLA (BF11) : taux par priorité, filiale et technicien, délais moyens, escalades. */
    INCIDENTS,
    /** Utilisateurs Wi-Fi simultanés par ville et par heure (simulée) de la journée. */
    AUDIENCE,
    /** IA prédictive (BF8) : pannes anticipées, temps gagné, Porteurs les plus à risque (ADMIN, DIRECTION). */
    PREDICTIONS
}
