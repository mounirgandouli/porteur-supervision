/** Rôles du realm Keycloak « tukhnanutha » (BF1). */
export type Role = 'ADMIN' | 'OPERATEUR' | 'RESPONSABLE_FILIALE' | 'TECHNICIEN' | 'DIRECTION';

export const ROLES: Role[] = ['ADMIN', 'OPERATEUR', 'RESPONSABLE_FILIALE', 'TECHNICIEN', 'DIRECTION'];

export const LIBELLES_ROLE: Record<Role, string> = {
  ADMIN: 'Administrateur',
  OPERATEUR: 'Opérateur',
  RESPONSABLE_FILIALE: 'Responsable filiale',
  TECHNICIEN: 'Technicien',
  DIRECTION: 'Direction',
};

/**
 * Ce que l'interface affiche selon les rôles. Les services vérifient les mêmes droits côté serveur :
 * masquer un bouton n'est qu'un confort, jamais la protection.
 */
export interface Permissions {
  /** Supervision complète du parc : pas pour un responsable de filiale, qui a son espace. */
  lireSupervision: boolean;
  /** Alertes (panneau, compteur, temps réel) : pas pour le TECHNICIEN, qui travaille sur ses interventions. */
  lireAlertes: boolean;
  lireParc: boolean;
  gererParc: boolean;
  lireRegles: boolean;
  modifierRegles: boolean;
  agirSurAlertes: boolean;
  forcerPannes: boolean;
  /** Commandes à distance (BF6) ; l'historique des commandes est visible par tous. */
  envoyerCommandes: boolean;
  /** Interventions (BF7) : lecture (dans son périmètre), planification, réalisation par le technicien. */
  lireInterventions: boolean;
  gererInterventions: boolean;
  realiserInterventions: boolean;
  /** Tableau de bord global et rapports (BF10) : ADMIN, DIRECTION. */
  lireRapports: boolean;
  /** Espace filiale (« Mes écrans », « Mon réseau »…) : le responsable pour sa filiale, ADMIN et DIRECTION pour toutes. */
  espaceFiliale: boolean;
  gererUtilisateurs: boolean;
  /** Incidents et SLA (BF11) : lecture dans son périmètre (le technicien ne voit que ses incidents), tous les rôles. */
  lireIncidents: boolean;
  /** Acquitter, résoudre, commenter, créer une intervention depuis un incident : ADMIN, OPERATEUR. */
  gererIncidents: boolean;
  /** Régler les délais SLA par priorité : ADMIN. */
  reglerSla: boolean;
  /** Délais SLA consultables (pas pour le technicien). */
  lireSla: boolean;
  /** Campagnes d'affichage (BF12) : lecture (ADMIN, OPERATEUR, DIRECTION, responsable TPUB). */
  lireCampagnes: boolean;
  /** Annonceurs et campagnes : créer, modifier, valider, suspendre (ADMIN, responsable de la filiale TPUB). */
  gererCampagnes: boolean;
  lireStock: boolean;
  gererStock: boolean;
  /** IA prédictive (BF8) : autonomie, risque et anomalies d'un Porteur, Porteurs à risque. */
  lirePredictions: boolean;
  /** Page « IA » : métriques des modèles, réentraînement (ADMIN). */
  gererIA: boolean;
  /** Lien « Supervision technique » (Grafana : santé des services, Kafka, indicateurs métier) : ADMIN. */
  superviserTechnique: boolean;
}

export function permissions(roles: readonly Role[], filiale: string | null = null): Permissions {
  const a = (...attendus: Role[]) => attendus.some((r) => roles.includes(r));
  // les campagnes (BF12) sont gérées par ADMIN et par le responsable de la filiale TPUB seulement
  const gestionnaireCampagnes = a('ADMIN') || (a('RESPONSABLE_FILIALE') && filiale === 'TPUB');
  return {
    lireSupervision: a('ADMIN', 'OPERATEUR', 'TECHNICIEN', 'DIRECTION'),
    lireAlertes: a('ADMIN', 'OPERATEUR', 'RESPONSABLE_FILIALE', 'DIRECTION'),
    lireParc: a('ADMIN', 'OPERATEUR'),
    gererParc: a('ADMIN'),
    lireRegles: a('ADMIN', 'OPERATEUR'),
    modifierRegles: a('ADMIN'),
    agirSurAlertes: a('ADMIN', 'OPERATEUR'),
    forcerPannes: a('ADMIN', 'OPERATEUR'),
    envoyerCommandes: a('ADMIN', 'OPERATEUR'),
    lireInterventions: a(...ROLES),
    gererInterventions: a('ADMIN', 'OPERATEUR'),
    realiserInterventions: a('TECHNICIEN'),
    lireRapports: a('ADMIN', 'DIRECTION'),
    espaceFiliale: a('ADMIN', 'DIRECTION', 'RESPONSABLE_FILIALE'),
    gererUtilisateurs: a('ADMIN'),
    lireIncidents: a(...ROLES),
    gererIncidents: a('ADMIN', 'OPERATEUR'),
    reglerSla: a('ADMIN'),
    lireSla: a('ADMIN', 'OPERATEUR', 'RESPONSABLE_FILIALE', 'DIRECTION'),
    lireCampagnes: gestionnaireCampagnes || a('OPERATEUR', 'DIRECTION'),
    gererCampagnes: gestionnaireCampagnes,
    lireStock: a('ADMIN', 'OPERATEUR', 'DIRECTION', 'TECHNICIEN'),
    gererStock: a('ADMIN', 'OPERATEUR'),
    lirePredictions: a('ADMIN', 'OPERATEUR', 'DIRECTION', 'TECHNICIEN'),
    gererIA: a('ADMIN'),
    superviserTechnique: a('ADMIN'),
  };
}

/** Rôle principal à afficher dans l'en-tête (le plus large). */
export function rolePrincipal(roles: readonly Role[]): Role | null {
  return ROLES.find((r) => roles.includes(r)) ?? null;
}

/**
 * Page d'accueil propre à un profil, au lieu de la supervision : « Mes interventions » pour un technicien,
 * son espace pour un responsable de filiale, le tableau de bord pour la Direction. null = la supervision.
 */
export function pageAccueil(p: Permissions): string | null {
  if (p.realiserInterventions && !p.gererInterventions) {
    return '/mes-interventions';
  }
  if (p.espaceFiliale && !p.lireSupervision) {
    return '/mon-espace';
  }
  if (p.lireRapports && !p.lireParc) {
    return '/tableau-de-bord';
  }
  return null;
}

/** Filiales et titre de leur espace (même correspondance que le service Rapports). */
export const ESPACES_FILIALES: Record<string, string> = {
  TPUB: 'Mes écrans',
  AEROLINK: 'Mon réseau',
  SPH_AIR: 'Mon énergie',
  AXGEN: 'Mon énergie',
  ANEO: 'Ma météo',
  TDC: 'Mes données',
  TPOT: 'Mes opérations',
};

/** Titre de l'espace d'un responsable (« Mon espace » sans filiale connue). */
export function titreEspace(filiale: string | null | undefined): string {
  return (filiale && ESPACES_FILIALES[filiale]) || 'Mon espace';
}
