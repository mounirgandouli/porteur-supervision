export type StatutPorteur = 'EN_SERVICE' | 'DEGRADE' | 'HORS_LIGNE';
export type TypePorteur = 'A' | 'B' | 'C' | 'D';
/** Cycle de vie administratif, géré par le service Parc. */
export type StatutParc = 'PLANIFIE' | 'EN_SERVICE' | 'EN_MAINTENANCE' | 'RETIRE';

export interface Porteur {
  code: string;
  type: TypePorteur;
  ville: string;
  latitude: number;
  longitude: number;
  statut: StatutPorteur;
  statutParc: StatutParc;
  raisons: string[];
  derniereMesureAt: string;
  /** Heure simulée (HH:mm) du dernier message, null pour un Porteur réel. */
  heureSimulee: string | null;
  batteriePct: number;
  productionW: number;
  consommationW: number;
  utilisateursWifi: number;
  debitMbps: number;
  ecranActif: boolean;
  temperatureC: number;
  /** Mode économie activé par commande à distance (écran à 40 %, consommation réduite). */
  modeEconomie: boolean;
  /** Contenu affiché par l'écran ; null pour un type D. */
  contenuEcran: string | null;
  /** Pannes simulées actives, projetées depuis le topic Kafka « pannes ». */
  pannesSimulees?: string[];
}

export interface Mesure {
  horodatage: string;
  batteriePct: number;
  productionSolaireW: number;
  productionEolienneW: number;
  consommationW: number;
  utilisateursWifi: number;
  debitMbps: number;
  ecranActif: boolean;
  temperatureC: number;
  humiditePct: number;
  ventKmh: number;
}

export interface Statistiques {
  total: number;
  enService: number;
  degrades: number;
  horsLigne: number;
  /** Exclus de enService, degrades et horsLigne. */
  enMaintenance: number;
  utilisateursWifi: number;
  batterieMoyennePct: number;
  productionTotaleW: number;
  consommationTotaleW: number;
  /** Heure simulée la plus récente (HH:mm), null hors simulation. */
  heureSimulee: string | null;
}

/** Accorde un mot avec un nombre : 0 et 1 au singulier, comme en français. */
export function accorder(nombre: number, singulier: string, pluriel = singulier + 's'): string {
  return Math.abs(nombre) < 2 ? singulier : pluriel;
}

/**
 * Statut montré dans la supervision : un Porteur en maintenance s'affiche « En maintenance » (gris)
 * quel que soit son état technique — son silence ou ses défauts sont attendus pendant l'intervention.
 */
export type StatutAffiche = StatutPorteur | 'EN_MAINTENANCE';

export function statutAffiche(p: Pick<Porteur, 'statut' | 'statutParc'>): StatutAffiche {
  return p.statutParc === 'EN_MAINTENANCE' ? 'EN_MAINTENANCE' : p.statut;
}

export const LIBELLES_STATUT_AFFICHE: Record<StatutAffiche, string> = {
  EN_SERVICE: 'En service',
  DEGRADE: 'Dégradé',
  HORS_LIGNE: 'Hors ligne',
  EN_MAINTENANCE: 'En maintenance',
};

export const COULEURS_STATUT_AFFICHE: Record<StatutAffiche, string> = {
  EN_SERVICE: '#34d399',
  DEGRADE: '#fb923c',
  HORS_LIGNE: '#f87171',
  EN_MAINTENANCE: '#9aa8bd',
};

export const LIBELLES_STATUT: Record<StatutPorteur, string> = {
  EN_SERVICE: 'En service',
  DEGRADE: 'Dégradé',
  HORS_LIGNE: 'Hors ligne',
};

export const LIBELLES_TYPE: Record<TypePorteur, string> = {
  A: 'Type A · écran 360°',
  B: 'Type B · double écran',
  C: 'Type C · écran simple',
  D: 'Type D · infrastructure',
};

/** Fiche d'un Porteur dans le service Parc (GET /api/parc/porteurs). */
export interface FicheParc {
  code: string;
  type: TypePorteur;
  ville: string;
  latitude: number;
  longitude: number;
  statut: StatutParc;
  dateMiseEnServicePrevue: string;
  miseEnServiceAt: string | null;
  motifMaintenance: string | null;
  retireAt: string | null;
  motifRetrait: string | null;
  creeAt: string;
  modifieAt: string;
  /** Planifié et jamais connecté : la suppression définitive est autorisée. */
  supprimable: boolean;
}

export interface Deplacement {
  id: number;
  ancienneVille: string;
  ancienneLatitude: number;
  ancienneLongitude: number;
  nouvelleVille: string;
  nouvelleLatitude: number;
  nouvelleLongitude: number;
  motif: string;
  effectueAt: string;
}

/** Réponse de création uniquement : le secret ne fait jamais partie des fiches relues. */
export interface PorteurCree extends FicheParc {
  motDePasseMqtt: string;
}

export interface NouveauPorteur {
  code: string;
  type: TypePorteur;
  ville: string;
  latitude: number;
  longitude: number;
  dateMiseEnServicePrevue: string;
}

export interface ModificationPorteur {
  type: TypePorteur;
  dateMiseEnServicePrevue: string;
  /** Correction de position, acceptée seulement pour un Porteur PLANIFIE (sans historique). */
  ville?: string;
  latitude?: number;
  longitude?: number;
}

export interface DemandeDeplacement {
  ville: string;
  latitude: number;
  longitude: number;
  motif: string;
}

export const LIBELLES_STATUT_PARC: Record<StatutParc, string> = {
  PLANIFIE: 'Planifié',
  EN_SERVICE: 'En service',
  EN_MAINTENANCE: 'En maintenance',
  RETIRE: 'Retiré',
};

export const COULEURS_STATUT_PARC: Record<StatutParc, string> = {
  PLANIFIE: '#60a5fa',
  EN_SERVICE: '#34d399',
  EN_MAINTENANCE: '#fb923c',
  RETIRE: '#9aa8bd',
};

/** Villes du jeu de données initial (mêmes centres que GenerateurParc du simulateur), proposées à la saisie. */
export const VILLES: { nom: string; latitude: number; longitude: number }[] = [
  { nom: 'Tunis', latitude: 36.8065, longitude: 10.1815 },
  { nom: 'Sousse', latitude: 35.8256, longitude: 10.636 },
  { nom: 'Sfax', latitude: 34.7406, longitude: 10.7603 },
  { nom: 'Nabeul', latitude: 36.4561, longitude: 10.7376 },
  { nom: 'Bizerte', latitude: 37.2744, longitude: 9.8739 },
  { nom: 'Kairouan', latitude: 35.6781, longitude: 10.0963 },
  { nom: 'Monastir', latitude: 35.7643, longitude: 10.8113 },
  { nom: 'Gabès', latitude: 33.8815, longitude: 10.0982 },
];

/* ---- Démonstrations : pannes forcées dans le simulateur (POST /api/demo/pannes) ---- */

/** ECHEC_COMMANDE : la prochaine commande à distance du Porteur échoue (démonstration du statut ECHOUEE). */
export type PanneSimulee = 'BATTERIE' | 'ECRAN' | 'RESEAU' | 'CAPTEURS_METEO' | 'AUCUNE' | 'ECHEC_COMMANDE' | 'DEGRADATION_BATTERIE';
export type SeveritePanne = 'LEGERE' | 'MOYENNE' | 'CRITIQUE';

/** Réglages réels de la démonstration (GET /api/demo/configuration). */
export interface ConfigurationDemo {
  periodeEnvoiSecondes: number;
  dureeParDefautEnvois: number;
  dureeMaxEnvois: number;
  maxCommandesGroupe: number;
}

/** Durées proposées, en nombre d'envois du simulateur : leur durée réelle dépend de la période configurée. */
export const DUREES_DEMO_ENVOIS = [20, 60, 180, 720];

/** « 100 secondes », « 5 minutes », « 1 heure » : durée réelle de n envois d'un simulateur qui émet toutes les periodeS s. */
export function formaterDureeDemo(envois: number, periodeS: number): string {
  const s = Math.round(envois * periodeS);
  if (s < 3600) return s % 60 === 0 ? `${s / 60} minute${s === 60 ? '' : 's'}` : `${s} secondes`;
  const h = s / 3600;
  return h === 1 ? '1 heure' : `${Number.isInteger(h) ? h : h.toFixed(1)} heures`;
}

export interface CommandePanne {
  porteurCode: string;
  panne: PanneSimulee;
  dureeTicks: number;
  severite?: SeveritePanne;
}

export interface DemandePannesGroupe {
  portee: 'PARC' | 'VILLE' | 'TYPE';
  ville?: string;
  type?: TypePorteur;
  pannes: PanneSimulee[];
  dureeTicks: number;
  severite: SeveritePanne;
}

export interface ResultatPannesGroupe {
  porteursCibles: number;
  commandesEnvoyees: number;
  porteursIgnoresSansEcran: number;
  portee: 'PARC' | 'VILLE' | 'TYPE';
  filtre: string;
}

/* ---- Alertes (service Alertes, port 8082) ---- */

export type Severite = 'MINEURE' | 'MAJEURE' | 'CRITIQUE';
export type StatutAlerte = 'OUVERTE' | 'ACQUITTEE' | 'RESOLUE' | 'CLOTUREE';
export type Metrique =
  | 'BATTERIE_PCT' | 'DEBIT_MBPS' | 'CONSOMMATION_W' | 'TEMPERATURE_C' | 'UTILISATEURS_WIFI' | 'ECRAN_ACTIF' | 'HORS_LIGNE';
export type Operateur = 'INFERIEUR' | 'INFERIEUR_OU_EGAL' | 'SUPERIEUR' | 'SUPERIEUR_OU_EGAL' | 'EGAL' | 'DIFFERENT';

export interface Alerte {
  id: number;
  porteurCode: string;
  regleId: number;
  regleNom: string;
  metrique: Metrique;
  severite: Severite;
  statut: StatutAlerte;
  message: string;
  valeurDeclenchement: number;
  derniereValeur: number;
  ouverteAt: string;
  acquitteeAt: string | null;
  resolueAt: string | null;
  clotureeAt: string | null;
  resolutionAutomatique: boolean;
  commentaireResolution: string | null;
  /** Intervention terminée sur ce problème (BF7) : l'alerte se résout à la mesure suivante dans les seuils. */
  interventionId?: number | null;
  /** REGLE, ou PREDICTION : alerte préventive de l'IA (BF8, sévérité MINEURE, regleId 0). */
  type?: 'REGLE' | 'PREDICTION';
}

/** Message reçu sur le WebSocket /topic/alertes. */
export interface EvenementAlerte {
  type: 'NOUVELLE' | 'MISE_A_JOUR';
  alerte: Alerte;
}

export interface RegleAlerte {
  id: number;
  nom: string;
  metrique: Metrique;
  operateur: Operateur;
  seuil: number;
  severite: Severite;
  active: boolean;
  condition: string;
}

export interface DemandeRegle {
  nom: string;
  metrique: Metrique;
  operateur: Operateur;
  seuil: number;
  severite: Severite;
  active: boolean;
}

export const LIBELLES_SEVERITE: Record<Severite, string> = {
  MINEURE: 'Mineure',
  MAJEURE: 'Majeure',
  CRITIQUE: 'Critique',
};

export const COULEURS_SEVERITE: Record<Severite, string> = {
  MINEURE: '#fbbf24',
  MAJEURE: '#fb923c',
  CRITIQUE: '#f87171',
};

/** Pour trier : les plus graves d'abord. */
export const RANG_SEVERITE: Record<Severite, number> = { CRITIQUE: 0, MAJEURE: 1, MINEURE: 2 };

export const LIBELLES_METRIQUE: Record<Metrique, string> = {
  BATTERIE_PCT: 'Batterie (%)',
  DEBIT_MBPS: 'Débit (Mbps)',
  CONSOMMATION_W: 'Consommation (W)',
  TEMPERATURE_C: 'Température (°C)',
  UTILISATEURS_WIFI: 'Utilisateurs Wi-Fi',
  ECRAN_ACTIF: 'Écran allumé (1 = oui, 0 = non)',
  HORS_LIGNE: 'Hors ligne (1 = oui)',
};

export const SYMBOLES_OPERATEUR: Record<Operateur, string> = {
  INFERIEUR: '<',
  INFERIEUR_OU_EGAL: '≤',
  SUPERIEUR: '>',
  SUPERIEUR_OU_EGAL: '≥',
  EGAL: '=',
  DIFFERENT: '≠',
};

/** Métriques à deux valeurs (0/1) : le seuil n'a pas de sens à modifier. */
export const METRIQUES_BOOLEENNES: Metrique[] = ['ECRAN_ACTIF', 'HORS_LIGNE'];

/** Mêmes couleurs que les variables CSS --ok, --alerte, --panne. */
export const COULEURS_STATUT: Record<StatutPorteur, string> = {
  EN_SERVICE: '#34d399',
  DEGRADE: '#fb923c',
  HORS_LIGNE: '#f87171',
};

/* ---- Commandes à distance (service Commandes, port 8085, BF6) ---- */

export type TypeCommande = 'REDEMARRER_COEUR' | 'MODE_ECONOMIE' | 'CHANGER_CONTENU_ECRAN';
export type StatutCommande = 'EN_ATTENTE' | 'ENVOYEE' | 'ACCUSEE' | 'EXECUTEE' | 'ECHOUEE' | 'EXPIREE';
export type CoeurPorteur = 'ECRAN' | 'ROUTEUR' | 'CAPTEURS';

export interface Commande {
  id: number;
  porteurCode: string;
  type: TypeCommande;
  /** {coeur} pour REDEMARRER_COEUR, {actif} pour MODE_ECONOMIE, {contenuId} pour CHANGER_CONTENU_ECRAN. */
  parametres: Record<string, unknown>;
  statut: StatutCommande;
  auteur: string;
  creeLe: string;
  dateEnvoi: string | null;
  dateAccuse: string | null;
  dateFin: string | null;
  message: string | null;
}

export interface DemandeCommande {
  porteurCode: string;
  type: TypeCommande;
  parametres: Record<string, unknown>;
}

export const LIBELLES_STATUT_COMMANDE: Record<StatutCommande, string> = {
  EN_ATTENTE: 'En attente',
  ENVOYEE: 'Envoyée',
  ACCUSEE: 'Reçue par le Porteur',
  EXECUTEE: 'Exécutée',
  ECHOUEE: 'Échouée',
  EXPIREE: 'Expirée',
};

export const COULEURS_STATUT_COMMANDE: Record<StatutCommande, string> = {
  EN_ATTENTE: '#9aa8bd',
  ENVOYEE: '#60a5fa',
  ACCUSEE: '#60a5fa',
  EXECUTEE: '#34d399',
  ECHOUEE: '#f87171',
  EXPIREE: '#fb923c',
};

/** Ordre du cycle de vie : un message reçu en retard ne doit jamais faire reculer le statut affiché. */
export const RANG_STATUT_COMMANDE: Record<StatutCommande, number> = {
  EN_ATTENTE: 0, ENVOYEE: 1, ACCUSEE: 2, EXECUTEE: 3, ECHOUEE: 3, EXPIREE: 3,
};

export function commandeEnCours(c: Pick<Commande, 'statut'>): boolean {
  return RANG_STATUT_COMMANDE[c.statut] < 3;
}

/** Contenus proposés pour CHANGER_CONTENU_ECRAN (identifiants de la régie publicitaire). */
export const CONTENUS_ECRAN: { id: string; libelle: string }[] = [
  { id: 'campagne-standard', libelle: 'Campagne standard' },
  { id: 'promo-ramadan', libelle: 'Promotion Ramadan' },
  { id: 'info-municipale', libelle: 'Information municipale' },
  { id: 'meteo-locale', libelle: 'Météo locale' },
  { id: 'evenement-culturel', libelle: 'Événement culturel' },
];

export function libelleContenu(id: string | null | undefined): string {
  return CONTENUS_ECRAN.find((c) => c.id === id)?.libelle ?? id ?? '—';
}

const COEURS: Record<CoeurPorteur, string> = { ECRAN: "l'écran", ROUTEUR: 'le routeur', CAPTEURS: 'les capteurs' };

/** Libellé d'une commande, ex. « Redémarrer l'écran », « Activer le mode économie ». */
export function libelleCommande(c: Pick<Commande, 'type' | 'parametres'>): string {
  switch (c.type) {
    case 'REDEMARRER_COEUR':
      return `Redémarrer ${COEURS[c.parametres['coeur'] as CoeurPorteur] ?? String(c.parametres['coeur'])}`;
    case 'MODE_ECONOMIE':
      return c.parametres['actif'] ? 'Activer le mode économie' : 'Désactiver le mode économie';
    case 'CHANGER_CONTENU_ECRAN':
      return `Afficher « ${libelleContenu(c.parametres['contenuId'] as string)} »`;
  }
}

/* ---- Interventions (service Interventions, port 8086, BF7) ---- */

export type Priorite = 'BASSE' | 'NORMALE' | 'HAUTE' | 'URGENTE';
export type StatutIntervention = 'PLANIFIEE' | 'EN_COURS' | 'TERMINEE' | 'ANNULEE';
export type NatureIntervention = 'CORRECTIVE' | 'PREVENTIVE';
export type DomaineControle = 'ENERGIE' | 'RESEAU' | 'ECRAN' | 'METEO';
export type ResultatControle = 'CONFORME' | 'A_SURVEILLER' | 'REPARATION_NECESSAIRE';
export type EtatSuiviEquipement = 'SUIVI_NORMAL' | 'A_TRAITER' | 'PLANIFIEE' | 'EN_COURS' | 'A_VERIFIER' | 'RESOLUE' | 'REOUVERTE';
export interface PieceRemplacee { reference: string; numeroSerie: string; }
export interface HistoriqueEquipement {
  porteurCode: string;
  domaine: DomaineControle;
  referenceInstallee: string | null;
  numeroSerieInstalle: string | null;
  dateInstallation: string | null;
  signalements: number;
  reparationsNecessaires: number;
  dernierSignalement: string | null;
  remplacementRecommande: boolean;
  recommandation: string;
  etatSuivi: EtatSuiviEquipement;
  interventionSuiviId: number | null;
  /** false : des contrôles existent mais aucune pièce n'a été inventoriée (absent des anciennes réponses : inventorié). */
  inventorie?: boolean;
  historique: { interventionId: number | null; date: string; action: 'INSTALLATION_INITIALE' | 'CONTROLE' | 'REMPLACEMENT'; resultat: ResultatControle | null; rapport: string | null; referencePiece: string | null; numeroSerie: string | null; referencePrecedente: string | null; numeroSeriePrecedent: string | null }[];
}
/**
 * Rang d'affichage d'un équipement : ce qui demande une action d'abord, ce qui est résolu en dernier.
 * 0 remplacement recommandé à traiter ou défaut revenu ; 1 défauts relevés sur un équipement non inventorié ;
 * 2 remplacement ou contrôle de suivi en cours ; 3 suivi normal ; 4 résolu.
 */
export function rangEquipement(e: HistoriqueEquipement): number {
  if (e.remplacementRecommande && (e.etatSuivi === 'A_TRAITER' || e.etatSuivi === 'REOUVERTE')) return 0;
  if (e.inventorie === false && e.signalements > 0) return 1;
  if (e.etatSuivi === 'PLANIFIEE' || e.etatSuivi === 'EN_COURS' || e.etatSuivi === 'A_VERIFIER' || e.remplacementRecommande) return 2;
  return e.etatSuivi === 'RESOLUE' ? 4 : 3;
}

/** Tri stable : à rang égal, l'ordre du serveur (les plus signalés d'abord) est conservé. */
export function trierEquipements(liste: HistoriqueEquipement[]): HistoriqueEquipement[] {
  return liste.map((e, i) => ({ e, i })).sort((a, b) => rangEquipement(a.e) - rangEquipement(b.e) || a.i - b.i).map((x) => x.e);
}

export interface NouvelEquipement { porteurCode: string; domaine: DomaineControle; reference: string; numeroSerie: string; }

export const DOMAINES_CONTROLE: DomaineControle[] = ['ENERGIE', 'RESEAU', 'ECRAN', 'METEO'];
export const LIBELLES_DOMAINE_CONTROLE: Record<DomaineControle, string> = {
  ENERGIE: 'Énergie et batterie', RESEAU: 'Réseau', ECRAN: 'Écran', METEO: 'Capteurs météo',
};
export const RESULTATS_CONTROLE: ResultatControle[] = ['CONFORME', 'A_SURVEILLER', 'REPARATION_NECESSAIRE'];
export const LIBELLES_RESULTAT_CONTROLE: Record<ResultatControle, string> = {
  CONFORME: 'Conforme', A_SURVEILLER: 'À surveiller', REPARATION_NECESSAIRE: 'Réparation nécessaire',
};

export const PRIORITES: Priorite[] = ['URGENTE', 'HAUTE', 'NORMALE', 'BASSE'];
export const STATUTS_INTERVENTION: StatutIntervention[] = ['PLANIFIEE', 'EN_COURS', 'TERMINEE', 'ANNULEE'];

export interface Intervention {
  id: number;
  porteurCode: string;
  alerteId: number | null;
  alerteMetrique: string | null;
  /** Incident (BF11) d'origine, absent ou null pour une intervention qui n'en vient pas. */
  incidentId?: number | null;
  commandeId: number | null;
  titre: string;
  description: string | null;
  priorite: Priorite;
  /** Identifiant Keycloak du technicien assigné, null tant que personne n'est assigné. */
  technicien: string | null;
  technicienNom: string | null;
  /** AAAA-MM-JJ */
  datePrevue: string;
  statut: StatutIntervention;
  creeLe: string;
  createur: string;
  dateDebut: string | null;
  dateFin: string | null;
  rapport: string | null;
  motifAnnulation: string | null;
  /** Absent sur les anciens enregistrements : ils sont interprétés comme correctifs. */
  nature?: NatureIntervention;
  domainesControle?: DomaineControle[];
  resultatsControle?: Partial<Record<DomaineControle, ResultatControle>>;
  piecesRemplacees?: Partial<Record<DomaineControle, PieceRemplacee>>;
  remplacementPlanifie?: boolean;
}

export interface NouvelleIntervention {
  /** Incident (BF11) d'origine ; absent quand l'intervention ne vient pas d'un incident. */
  incidentId?: number;
  porteurCode: string;
  alerteId: number | null;
  commandeId: number | null;
  titre: string;
  description: string | null;
  priorite: Priorite;
  technicien: string | null;
  datePrevue: string;
  nature: NatureIntervention;
  domainesControle: DomaineControle[];
  remplacementPlanifie: boolean;
}

/** Compte Keycloak ayant le rôle TECHNICIEN (GET /api/utilisateurs/techniciens). */
export interface Technicien {
  id: string;
  identifiant: string;
  nom: string;
  /** Faux = compte désactivé (l'annuaire ne renvoie que des actifs ; le planificateur reste prudent). */
  actif?: boolean;
}

export const LIBELLES_PRIORITE: Record<Priorite, string> = {
  BASSE: 'Basse', NORMALE: 'Normale', HAUTE: 'Haute', URGENTE: 'Urgente',
};

export const COULEURS_PRIORITE: Record<Priorite, string> = {
  BASSE: '#9aa8bd', NORMALE: '#60a5fa', HAUTE: '#fb923c', URGENTE: '#f87171',
};

export const LIBELLES_STATUT_INTERVENTION: Record<StatutIntervention, string> = {
  PLANIFIEE: 'Planifiée', EN_COURS: 'En cours', TERMINEE: 'Terminée', ANNULEE: 'Annulée',
};

export const COULEURS_STATUT_INTERVENTION: Record<StatutIntervention, string> = {
  PLANIFIEE: '#60a5fa', EN_COURS: '#fb923c', TERMINEE: '#34d399', ANNULEE: '#9aa8bd',
};

/** Priorité proposée pour une intervention créée depuis une alerte, selon sa sévérité. */
export const PRIORITE_DEPUIS_SEVERITE: Record<Severite, Priorite> = {
  MINEURE: 'NORMALE', MAJEURE: 'HAUTE', CRITIQUE: 'URGENTE',
};

/**
 * Paramètres d'URL qui ouvrent la page Interventions avec le formulaire de création pré-rempli
 * (depuis une alerte, une commande échouée ou la fiche d'un Porteur).
 */
export interface PreRemplissage {
  porteur: string;
  /** Incident (BF11) d'origine. */
  incident?: number;
  alerte?: number;
  commande?: number;
  titre?: string;
  description?: string;
  priorite?: Priorite;
  /** Contrôle préventif (alerte préventive de l'IA) : nature et domaine à contrôler. */
  nature?: NatureIntervention;
  domaine?: DomaineControle;
}

export function depuisAlerte(a: Pick<Alerte, 'id' | 'porteurCode' | 'message' | 'severite'>): PreRemplissage {
  return { porteur: a.porteurCode, alerte: a.id, titre: a.message, priorite: PRIORITE_DEPUIS_SEVERITE[a.severite] };
}

const DOMAINE_DEPUIS_METRIQUE: Record<string, DomaineControle> = {
  BATTERIE_PCT: 'ENERGIE', CONSOMMATION_W: 'ENERGIE', DEBIT_MBPS: 'RESEAU', UTILISATEURS_WIFI: 'RESEAU',
  HORS_LIGNE: 'RESEAU', ECRAN_ACTIF: 'ECRAN', TEMPERATURE_C: 'METEO',
};

/**
 * Formulaire d'intervention pré-rempli depuis une alerte préventive de l'IA (type PREDICTION) : contrôle préventif
 * sur le domaine de la métrique, titre et description tirés de la prédiction (autonomie, risque). L'opérateur valide.
 */
export function depuisAlertePreventive(
  a: Pick<Alerte, 'id' | 'porteurCode' | 'message' | 'metrique'>, incident?: number,
): PreRemplissage {
  return {
    porteur: a.porteurCode,
    alerte: a.id,
    ...(incident !== undefined ? { incident } : {}),
    nature: 'PREVENTIVE',
    domaine: DOMAINE_DEPUIS_METRIQUE[a.metrique] ?? 'ENERGIE',
    titre: `Contrôle préventif · ${a.porteurCode}`.slice(0, 120),
    description: `Alerte préventive de l'IA #${a.id} : ${a.message}. Vérifier sur site et consigner le résultat du contrôle.`,
    priorite: 'NORMALE',
  };
}

/** Un incident dont toutes les alertes actives sont préventives (IA) se traite par un contrôle préventif. */
export function depuisIncidentPreventif(
  i: Pick<Incident, 'id' | 'porteurCode' | 'alertes'>,
): PreRemplissage | null {
  const actives = i.alertes.filter((a) => a.statut === 'OUVERTE' || a.statut === 'ACQUITTEE');
  if (actives.length === 0 || actives.some((a) => a.type !== 'PREDICTION' || a.alerteId === null)) return null;
  const a = actives[0];
  return depuisAlertePreventive(
    { id: a.alerteId!, porteurCode: i.porteurCode, message: a.message, metrique: (a.metrique ?? 'BATTERIE_PCT') as Metrique }, i.id);
}

export function depuisCommande(c: Pick<Commande, 'id' | 'porteurCode' | 'type' | 'parametres' | 'statut' | 'message'>): PreRemplissage {
  const tentee = libelleCommande(c);
  return {
    porteur: c.porteurCode,
    commande: c.id,
    titre: `${tentee} : ${c.statut === 'EXPIREE' ? 'sans réponse' : 'échec'}`,
    description: `Commande #${c.id} « ${tentee} » ${c.statut === 'EXPIREE' ? 'expirée' : 'échouée'}`
      + (c.message ? ` : ${c.message}` : '') + '.',
    priorite: 'HAUTE',
  };
}

/* ---- Rapports et tableau de bord de la Direction (service Rapports, port 8087, BF10) ---- */

export type PeriodeRapport = 'AUJOURDHUI' | 'SEPT_JOURS' | 'TRENTE_JOURS' | 'PERSONNALISEE';
export type SectionRapport =
  | 'DISPONIBILITE' | 'DISPONIBILITE_RESEAU' | 'DISPONIBILITE_ECRANS' | 'ENERGIE' | 'ALERTES' | 'COMMANDES'
  | 'INTERVENTIONS' | 'INCIDENTS' | 'AUDIENCE' | 'PREDICTIONS';

export const LIBELLES_PERIODE: Record<PeriodeRapport, string> = {
  AUJOURDHUI: "Aujourd'hui", SEPT_JOURS: '7 jours', TRENTE_JOURS: '30 jours', PERSONNALISEE: 'Personnalisée',
};

export interface FiltresRapport {
  periode: PeriodeRapport;
  /** AAAA-MM-JJ, seulement pour PERSONNALISEE */
  debut?: string | null;
  fin?: string | null;
  ville?: string | null;
  type?: TypePorteur | null;
}

/** Valeur nommée (tranche, ville, heure) ; null = aucune donnée. */
export interface PointRapport {
  libelle: string;
  valeur: number | null;
}

export interface LigneDisponibilite {
  libelle: string;
  enService: number | null;
  reseau: number | null;
  ecrans: number | null;
}

export interface Indicateurs {
  periode: { code: PeriodeRapport; libelle: string; debut: string; fin: string };
  ville: string | null;
  type: string | null;
  villes: string[];
  types: string[];
  /** Filiale d'un responsable ; null pour ADMIN et DIRECTION. */
  filiale: string | null;
  sections: SectionRapport[];
  nombrePorteurs: number;
  genereLe: string;
  disponibilite: {
    tauxEnService: number | null;
    tauxDegrade: number | null;
    tauxReseau: number | null;
    tauxEcrans: number | null;
    parVille: LigneDisponibilite[];
    evolution: LigneDisponibilite[];
    parPorteur: {
      code: string; ville: string; type: string; enService: number | null; degrade: number | null;
      reseau: number | null; ecrans: number | null;
    }[];
  } | null;
  energie: {
    solaireKwh: number | null; eolienKwh: number | null; productionKwh: number | null; consommationKwh: number | null;
    bilanKwh: number | null;
    evolution: { libelle: string; solaireKwh: number | null; eolienKwh: number | null; consommationKwh: number | null }[];
    parVille: { ville: string; productionKwh: number | null; consommationKwh: number | null; bilanKwh: number | null }[];
  } | null;
  alertes: {
    total: number;
    parSeverite: Record<string, number>;
    parFiliale: Record<string, number>;
    delaiMoyenAcquittementMin: number | null;
    delaiMoyenResolutionMin: number | null;
    evolution: PointRapport[];
  } | null;
  commandes: {
    total: number; terminees: number; tauxReussite: number | null;
    parType: { type: TypeCommande; total: number; executees: number; echouees: number; expirees: number; enCours: number;
      tauxReussite: number | null }[];
  } | null;
  interventions: {
    total: number;
    parStatut: Record<string, number>;
    delaiMoyenResolutionH: number | null;
    parTechnicien: { technicien: string; nom: string; total: number; terminees: number; delaiMoyenResolutionH: number | null }[];
  } | null;
  audience: { moyenneSimultanee: number | null; parVille: PointRapport[]; parHeure: PointRapport[] } | null;
  /** IA prédictive (BF8), ADMIN et DIRECTION ; absente des anciennes réponses. */
  predictions?: IndicateursPredictions | null;
  /** Incidents et SLA (BF11) ; absents des anciennes réponses et hors du périmètre de certaines filiales. */
  incidents?: IndicateursIncidents | null;
}

export interface LigneSlaRapport {
  cle: string;
  total: number;
  acquittementsRespectes: number;
  acquittementsManques: number;
  tauxAcquittement: number | null;
  resolutionsRespectees: number;
  resolutionsManquees: number;
  tauxResolution: number | null;
  delaiMoyenAcquittementMin: number | null;
  delaiMoyenResolutionMin: number | null;
  escalades1: number;
  escalades2: number;
}

export interface IndicateursIncidents {
  global: LigneSlaRapport;
  parPriorite: LigneSlaRapport[];
  parFiliale: LigneSlaRapport[];
  /** null quand le périmètre n'inclut pas le détail par technicien. */
  parTechnicien: LigneSlaRapport[] | null;
  synthese: string;
}

export interface IndicateursPredictions {
  pannes: number;
  anticipees: number;
  tauxAnticipation: number | null;
  gainMoyenSecondes: number | null;
  gainMoyenTexte: string | null;
  alertesPreventives: number;
  porteursARisque: {
    code: string; ville: string | null; type: string | null; risque: number; autonomieH: number | null;
    batteriePct: number | null; explication: string | null; horodatage: string;
  }[];
  detail: { code: string; metrique: string; panneAt: string; preventiveAt: string; gainSecondes: number }[];
  synthese: string;
}

/* ---- Espaces filiales (service Rapports) : contenu générique, mis en forme par features/espace ---- */

export type EtatEspace = 'OK' | 'ATTENTION' | 'PROBLEME' | 'INACTIF';
export type TendanceChiffre = 'HAUSSE' | 'BAISSE' | 'STABLE' | 'INCONNUE';
/** Sens dans lequel une évolution est une bonne nouvelle (NEUTRE : ni bon ni mauvais). */
export type SensChiffre = 'HAUSSE' | 'BAISSE' | 'NEUTRE';

export interface ChiffreCle {
  cle: string;
  libelle: string;
  valeur: number | null;
  /** Valeur telle qu'affichée : « 25 sur 26 », « 97,6 % ». */
  texte: string;
  unite: string;
  precedent: number | null;
  tendance: TendanceChiffre;
  sens: SensChiffre;
  objectif: number | null;
  objectifTexte: string | null;
  atteint: boolean | null;
  explication: string;
}

export interface PointEspace {
  code: string;
  ville: string | null;
  latitude: number;
  longitude: number;
  etat: EtatEspace;
  libelle: string;
}

export interface Espace {
  filiale: string;
  espace: 'ECRANS' | 'RESEAU' | 'ENERGIE' | 'METEO' | 'DONNEES' | 'OPERATIONS';
  titre: string;
  periode: string;
  debut: string;
  fin: string;
  genereLe: string;
  synthese: string[];
  recommandation: string;
  chiffres: ChiffreCle[];
  carte: PointEspace[];
  porteurs: {
    colonnes: { cle: string; libelle: string }[];
    lignes: { code: string; ville: string; etat: EtatEspace; valeurs: Record<string, string> }[];
  };
  graphiques: {
    titre: string;
    type: 'COURBES' | 'BARRES';
    unite: string;
    categories: string[];
    series: { nom: string; valeurs: (number | null)[] }[];
  }[];
  incidents: {
    debut: string;
    fin: string | null;
    code: string;
    ville: string;
    description: string;
    gravite: string;
    duree: string;
    etat: string;
  }[];
  details: { titre: string; colonnes: string[]; lignes: string[][] }[];
}

export const COULEURS_ETAT_ESPACE: Record<EtatEspace, string> = {
  OK: '#34d399', ATTENTION: '#fbbf24', PROBLEME: '#f87171', INACTIF: '#9aa8bd',
};

export const LIBELLES_ETAT_ESPACE: Record<EtatEspace, string> = {
  OK: 'Tout va bien', ATTENTION: 'À surveiller', PROBLEME: 'Problème', INACTIF: 'Inactif',
};

/** Rapport hebdomadaire disponible (généré chaque lundi pour la semaine précédente). */
export interface RapportHebdomadaire {
  id: number;
  filiale: string;
  /** AAAA-MM-JJ (lundi) */
  debut: string;
  /** AAAA-MM-JJ (dimanche) */
  fin: string;
  genereLe: string;
}

/* ---- IA prédictive (BF8, service ia-service, /api/ia) ---- */

export type MetriqueIA = 'CONSOMMATION' | 'PRODUCTION' | 'DEBIT' | 'TEMPERATURE' | 'ECRAN' | 'BATTERIE';

export const LIBELLES_METRIQUE_IA: Record<MetriqueIA, string> = {
  CONSOMMATION: 'Consommation',
  PRODUCTION: 'Production',
  DEBIT: 'Débit',
  TEMPERATURE: 'Température',
  ECRAN: 'Écran',
  BATTERIE: 'Batterie',
};

/** Pièce de rechange et état de son stock (service Interventions) ; « stockBas » : quantité au seuil minimal ou en dessous. */
export interface PieceStock {
  reference: string;
  libelle: string;
  quantite: number;
  seuilMinimal: number;
  stockBas: boolean;
}

/** Mouvement de stock : quantité négative pour une sortie (intervention), positive pour un réapprovisionnement. */
export interface MouvementStock {
  id: number;
  date: string;
  pieceReference: string;
  quantite: number;
  type: 'REAPPROVISIONNEMENT' | 'SORTIE_INTERVENTION';
  interventionId: number | null;
  auteur: string;
}

/** Pièce de rechange déclarée par le technicien en terminant une intervention. */
export interface PieceUtilisee {
  reference: string;
  quantite: number;
}

/** Extrait de la documentation qui fonde une réponse de l'assistant (fichier et section d'origine). */
export interface SourceAssistant {
  fichier: string;
  section: string;
  extrait: string;
  /** « DOCUMENTATION » ou « RETOUR_EXPERIENCE » (rapport d'une intervention terminée). */
  origine: 'DOCUMENTATION' | 'RETOUR_EXPERIENCE';
}

/** Document de la base de connaissances de l'assistant (documentation d'usage, document métier ou retour d'expérience). */
export interface DocumentConnaissance {
  id: number;
  source: string;
  titre: string;
  origine: 'DOCUMENTATION' | 'RETOUR_EXPERIENCE';
  porteurCode: string | null;
  passages: number;
  date: string;
}

/** Réponse de l'assistant IA : « genere » (Gemini, à partir des extraits) ou « extraits » (recherche documentaire seule). */
export interface ReponseAssistant {
  reponse: string;
  sources: SourceAssistant[];
  phrasesCles: string[];
  mode: 'genere' | 'extraits';
}

/** Dernière prédiction d'un Porteur (autonomie en heures simulées, risque de panne dans l'heure de 0 à 100). */
export interface PredictionPorteur {
  mesureLe?: string;
  calculeeLe?: string;
  expireLe?: string;
  fraicheur?: 'ACTUELLE' | 'PERIMEE';
  validiteSecondes?: number;
  ancienneteSecondes?: number;
  porteurCode: string;
  type: TypePorteur;
  ville: string | null;
  horodatage: string;
  heureSimulee: string | null;
  batteriePct: number;
  autonomieH: number;
  autonomieExplication: string;
  risque: number;
  risqueExplication: string;
  anomalie: boolean;
  scoreAnomalie: number;
  metriqueEnCause: MetriqueIA | null;
  anomalieExplication: string | null;
  metriqueAlerte: Metrique | null;
  explication: string;
  pannesRecentes: string[];
  modeleEntraineLe: string | null;
  /** Seulement dans GET /api/ia/porteurs/{code}. */
  anomaliesRecentes?: AnomalieIA[];
  /** Recommandation indicative, calculée à partir des sorties BF8 et de la fraîcheur de la télémétrie. */
  maintenance?: RecommandationMaintenanceIA;
}

export interface RecommandationMaintenanceIA {
  niveau: 'FAIBLE' | 'MOYEN' | 'ELEVE' | 'INDETERMINE';
  action: 'SURVEILLER' | 'INSPECTER' | 'PLANIFIER_INTERVENTION' | 'ACTUALISER_MESURES';
  domaine: DomaineControle;
  facteurs: string[];
  decisionHumaine: boolean;
  limites: string;
}

export interface AnomalieIA {
  debut: string;
  fin: string;
  metrique: MetriqueIA;
  explication: string;
  score: number;
  mesures: number;
  enCours: boolean;
}

export interface ImportanceVariable {
  variable: string;
  libelle: string;
  importance: number;
}

export interface MetriquesClassement {
  precision: number | null;
  rappel: number | null;
  f1: number | null;
}

export interface MetriquesAnomaliesIA extends MetriquesClassement {
  seuil?: number;
  anomalies_test?: number;
}

export interface MetriquesAutonomieIA {
  mae_h: number | null;
  mae_lineaire_h: number | null;
  mae_moins_12h?: number | null;
  mae_lineaire_moins_12h?: number | null;
  lignes_test?: number;
}

export interface MetriquesRisqueIA extends MetriquesClassement {
  pannes_test?: number;
}

export interface MetriquesEvaluationIA {
  anomalies: MetriquesAnomaliesIA;
  autonomie: MetriquesAutonomieIA;
  risque: MetriquesRisqueIA;
}

/** Page « IA » de l'ADMIN : validations séparées, importance des variables, entraînements. */
export interface EtatModelesIA {
  entraineLe: string | null;
  source: string;
  lignes: number;
  metriques: {
    evaluations?: EvaluationIA[];
    /** Null dans le résumé du modèle : les scores sont portés par chaque validation. */
    anomalies: MetriquesAnomaliesIA;
    autonomie: MetriquesAutonomieIA;
    risque: MetriquesRisqueIA;
  };
  importances: { anomalies: ImportanceVariable[]; autonomie: ImportanceVariable[]; risque: ImportanceVariable[] };
  historique: { entraineLe: string; declencheur: string; source: string; lignes: number; metriques: EtatModelesIA['metriques'] }[];
  mesuresEnMemoire: number;
  acceleration: number;
}

export interface EvaluationIA {
  origine: string;
  protocole: 'chronologique' | 'porteurs_exclus' | string;
  statut: string;
  raison: string | null;
  limites?: string;
  apprentissage?: PeriodeEvaluationIA;
  test?: PeriodeEvaluationIA;
  metriques: MetriquesEvaluationIA | null;
}

export interface PeriodeEvaluationIA {
  lignes: number;
  porteurs: number;
  periodeSimuleeH: number[] | null;
  periodeReelleEpochS: number[] | null;
  anomalies: number;
  evenementsPanne: number;
  autonomiesObservables: number;
  risquesObservables: number;
  fenetresAvecPanne: number;
}

/** Recalcul local à chaque interrogation, même si le service IA est momentanément indisponible. */
export function predictionPerimee(p: PredictionPorteur, maintenant = Date.now()): boolean {
  const mesure = Date.parse(p.mesureLe ?? p.horodatage);
  const expiration = p.expireLe ? Date.parse(p.expireLe) : mesure + (p.validiteSecondes ?? 60) * 1000;
  return p.fraicheur === 'PERIMEE' || !Number.isFinite(mesure) || !Number.isFinite(expiration)
    || mesure > maintenant || maintenant > expiration;
}

/** Couleur du score de risque : vert, orange au-delà de 40, rouge au-delà de 70 (seuil de l'alerte préventive). */
export function couleurRisque(risque: number): string {
  return risque > 70 ? '#f87171' : risque > 40 ? '#fb923c' : '#34d399';
}

/** « 2,4 h », « 45 min », « plus de 24 h ». */
export function texteAutonomie(h: number | null | undefined): string {
  if (h === null || h === undefined) {
    return '—';
  }
  if (h >= 23.5) {
    return '24 h (plafond)';
  }
  if (h < 1) {
    return `${Math.round(h * 60)} min`;
  }
  return `${h.toFixed(1).replace('.', ',')} h`;
}

/* ---- Incidents, SLA et escalade (service Incidents, port 8089, BF11) ---- */

export type PrioriteIncident = 'CRITIQUE' | 'HAUTE' | 'MOYENNE' | 'BASSE';
export const PRIORITES_INCIDENT: PrioriteIncident[] = ['CRITIQUE', 'HAUTE', 'MOYENNE', 'BASSE'];
export const LIBELLES_PRIORITE_INCIDENT: Record<PrioriteIncident, string> = {
  CRITIQUE: 'Critique', HAUTE: 'Haute', MOYENNE: 'Moyenne', BASSE: 'Basse',
};
export const COULEURS_PRIORITE_INCIDENT: Record<PrioriteIncident, string> = {
  CRITIQUE: '#f87171', HAUTE: '#fb923c', MOYENNE: '#fbbf24', BASSE: '#9aa8bd',
};

export type StatutIncident = 'OUVERT' | 'ACQUITTE' | 'EN_INTERVENTION' | 'RESOLU' | 'CLOTURE';
export const STATUTS_INCIDENT: StatutIncident[] = ['OUVERT', 'ACQUITTE', 'EN_INTERVENTION', 'RESOLU', 'CLOTURE'];
export const LIBELLES_STATUT_INCIDENT: Record<StatutIncident, string> = {
  OUVERT: 'Ouvert', ACQUITTE: 'Acquitté', EN_INTERVENTION: 'En intervention', RESOLU: 'Résolu', CLOTURE: 'Clôturé',
};

export type NiveauEscalade = 'RAPPEL' | 'ESCALADE_1' | 'ESCALADE_2';
export const LIBELLES_ESCALADE: Record<NiveauEscalade, string> = {
  RAPPEL: 'Rappel', ESCALADE_1: 'Escalade niveau 1', ESCALADE_2: 'Escalade niveau 2',
};

export type TypeEvenementIncident =
  | 'OUVERTURE' | 'ALERTE_RATTACHEE' | 'ALERTE_RESOLUE' | 'ALERTE_REMPLACEE' | 'PRIORITE_RELEVEE' | 'ACQUITTEMENT'
  | 'INTERVENTION' | 'RESOLUTION_PROPOSEE' | 'RESOLUTION' | 'REOUVERTURE' | 'CLOTURE' | 'COMMENTAIRE' | 'ESCALADE';

export interface AlerteIncident {
  /** null pour un technicien : il ne reçoit que les motifs. */
  alerteId: number | null;
  regleNom: string | null;
  metrique: string | null;
  severite: Severite;
  type: 'REGLE' | 'PREDICTION';
  statut: StatutAlerte;
  message: string;
  ouverteLe: string;
  resolueLe: string | null;
  remplaceeParAlerteId: number | null;
}

export interface InterventionLieeIncident {
  interventionId: number;
  technicien: string | null;
  statut: StatutIntervention;
}

export interface EvenementIncident {
  instant: string;
  type: TypeEvenementIncident;
  auteur: string;
  detail: string;
}

/** Incident tel que renvoyé par l'API (compteurs calculés par le serveur à l'instant heureServeur). */
export interface Incident {
  id: number;
  numero: string;
  porteurCode: string;
  statut: StatutIncident;
  priorite: PrioriteIncident;
  creeLe: string;
  debutSla: string;
  echeanceAcquittement: string;
  echeanceResolution: string;
  acquitteLe: string | null;
  acquittePar: string | null;
  resoluLe: string | null;
  resoluPar: string | null;
  commentaireResolution: string | null;
  clotureLe: string | null;
  reouvertures: number;
  resolutionProposee: boolean;
  slaAcquittementRespecte: boolean | null;
  slaResolutionRespecte: boolean | null;
  /** Secondes avant l'échéance (négatif = dépassée) ; null si l'étape est faite ou l'incident terminé. */
  restantAcquittementS: number | null;
  restantResolutionS: number | null;
  escaladeMax: NiveauEscalade | null;
  /** Escalade du cycle en cours : une réouverture repart de zéro. */
  escaladeCycle: NiveauEscalade | null;
  metriques: string[];
  techniciens: string[];
  alertes: AlerteIncident[];
  interventions: InterventionLieeIncident[];
  evenements: EvenementIncident[];
  heureServeur: string;
}

export interface SyntheseIncidents {
  actifs: number;
  aAcquitter: number;
  enRetard: number;
  resolutionsProposees: number;
  actifsParPriorite: Record<PrioriteIncident, number>;
  heureServeur: string;
}

export interface SlaPriorite {
  priorite: PrioriteIncident;
  acquittementMinutes: number;
  resolutionMinutes: number;
}

/** Message de la file personnelle /user/queue/incidents (changement d'incident ou notification d'escalade). */
export interface MessageIncident {
  type: 'INCIDENT' | NiveauEscalade;
  incident: Incident;
  message: string | null;
}

export type UrgenceSla = 'ok' | 'bientot' | 'depasse';

/** Secondes -> « 12 min 05 s », « 3 h 44 », « 2 j 4 h » (valeur absolue). */
export function formaterDuree(secondes: number): string {
  const s = Math.abs(Math.trunc(secondes));
  if (s < 3600) {
    const m = Math.floor(s / 60);
    return m === 0 ? `${s} s` : `${m} min ${String(s % 60).padStart(2, '0')} s`;
  }
  if (s < 86400) {
    return `${Math.floor(s / 3600)} h ${String(Math.floor((s % 3600) / 60)).padStart(2, '0')}`;
  }
  return `${Math.floor(s / 86400)} j ${Math.floor((s % 86400) / 3600)} h`;
}

/** Texte et urgence d'un compteur SLA : « Reste 12 min 05 s » ou « Dépassé de 3 min 10 s ». */
export function compteurSla(restantS: number | null): { texte: string; urgence: UrgenceSla } | null {
  if (restantS === null) {
    return null;
  }
  if (restantS < 0) {
    return { texte: `Dépassé de ${formaterDuree(restantS)}`, urgence: 'depasse' };
  }
  return { texte: `Reste ${formaterDuree(restantS)}`, urgence: restantS < 900 ? 'bientot' : 'ok' };
}

/** Pré-remplissage de la création d'intervention depuis un incident (paramètres d'URL de /interventions). */
export function depuisIncident(i: Pick<Incident, 'id' | 'numero' | 'porteurCode' | 'priorite' | 'alertes'>): PreRemplissage {
  const principale = i.alertes.find(
    (a) => a.type === 'REGLE' && a.alerteId !== null && (a.statut === 'OUVERTE' || a.statut === 'ACQUITTEE'));
  const priorites: Record<PrioriteIncident, Priorite> = { CRITIQUE: 'URGENTE', HAUTE: 'HAUTE', MOYENNE: 'NORMALE', BASSE: 'BASSE' };
  return {
    porteur: i.porteurCode,
    incident: i.id,
    alerte: principale?.alerteId ?? undefined,
    titre: `Incident ${i.numero}${principale ? ' : ' + principale.message : ''}`.slice(0, 120),
    priorite: priorites[i.priorite],
  };
}

// ------------------------------------------------------------------ campagnes d'affichage TPUB (BF12)

export type StatutCampagne = 'BROUILLON' | 'PLANIFIEE' | 'EN_COURS' | 'TERMINEE' | 'SUSPENDUE';
export const STATUTS_CAMPAGNE: StatutCampagne[] = ['BROUILLON', 'PLANIFIEE', 'EN_COURS', 'TERMINEE', 'SUSPENDUE'];
export const LIBELLES_STATUT_CAMPAGNE: Record<StatutCampagne, string> = {
  BROUILLON: 'Brouillon',
  PLANIFIEE: 'Planifiée',
  EN_COURS: 'En cours',
  TERMINEE: 'Terminée',
  SUSPENDUE: 'Suspendue',
};

export type SecteurAnnonceur =
  | 'COMMERCE' | 'RESTAURATION' | 'BANQUE_ASSURANCE' | 'TELECOMS' | 'AUTOMOBILE' | 'TOURISME' | 'INSTITUTIONNEL' | 'AUTRE';
export const SECTEURS_ANNONCEUR: SecteurAnnonceur[] = [
  'COMMERCE', 'RESTAURATION', 'BANQUE_ASSURANCE', 'TELECOMS', 'AUTOMOBILE', 'TOURISME', 'INSTITUTIONNEL', 'AUTRE',
];
export const LIBELLES_SECTEUR: Record<SecteurAnnonceur, string> = {
  COMMERCE: 'Commerce',
  RESTAURATION: 'Restauration',
  BANQUE_ASSURANCE: 'Banque et assurance',
  TELECOMS: 'Télécoms',
  AUTOMOBILE: 'Automobile',
  TOURISME: 'Tourisme',
  INSTITUTIONNEL: 'Institutionnel',
  AUTRE: 'Autre',
};

export interface Annonceur {
  id: number;
  nom: string;
  contactNom: string;
  contactCourriel: string | null;
  contactTelephone: string | null;
  secteur: SecteurAnnonceur;
  secteurLibelle: string;
  actif: boolean;
}

export interface DemandeAnnonceur {
  nom: string;
  contactNom: string;
  contactCourriel: string | null;
  contactTelephone: string | null;
  secteur: SecteurAnnonceur;
  actif?: boolean;
}

export interface CreneauCampagne {
  debut: string;
  fin: string;
}

export interface VisuelCampagne {
  nomOrigine: string;
  typeMime: string;
  largeur: number;
  hauteur: number;
  taille: number;
  sha256: string;
  televerseLe: string;
}

export interface Campagne {
  id: number;
  annonceurId: number;
  annonceurNom: string;
  titre: string;
  dateDebut: string;
  dateFin: string;
  creneaux: CreneauCampagne[];
  villes: string[];
  types: string[];
  porteurs: string[];
  statut: StatutCampagne;
  statutLibelle: string;
  /** Liste d'écrans figée à la validation. */
  ecrans: string[];
  avecVisuel: boolean;
  visuel: VisuelCampagne | null;
  valideeLe: string | null;
}

export interface DemandeCampagne {
  annonceurId: number;
  titre: string;
  dateDebut: string;
  dateFin: string;
  creneaux: CreneauCampagne[];
  villes: string[];
  types: string[];
  porteurs: string[];
}

export interface EcranCible {
  code: string;
  ville: string;
  type: string;
  statutParc: string;
}

export interface ConflitCampagne {
  campagneId: number;
  titre: string;
  ecrans: string[];
  creneaux: string[];
}

export interface ApercuCampagne {
  ecrans: EcranCible[];
  conflits: ConflitCampagne[];
}

export interface EcranResultat {
  code: string;
  ville: string;
  type: string;
  heuresPrevues: number;
  heuresDiffusees: number;
  tauxDiffusionPct: number;
  audienceMoyenne: number;
  interruptions: number;
  heuresPerduesParCause: Record<string, number>;
}

export interface VilleResultat {
  ville: string;
  ecrans: number;
  heuresPrevues: number;
  heuresDiffusees: number;
  tauxDiffusionPct: number;
  audienceEstimee: number;
}

export interface InterruptionResultat {
  porteurCode: string;
  ville: string;
  cause: string;
  causeLibelle: string;
  debut: string;
  fin: string | null;
  dureeSimuleeMin: number | null;
  dureeReelleS: number | null;
}

export interface ResultatsCampagne {
  campagneId: number;
  titre: string;
  annonceurNom: string;
  statut: StatutCampagne;
  statutLibelle: string;
  dateDebut: string;
  dateFin: string;
  heuresPrevues: number;
  heuresDiffusees: number;
  tauxDiffusionPct: number;
  audienceEstimee: number;
  utilisateurHeures: number;
  ecrans: EcranResultat[];
  villes: VilleResultat[];
  interruptions: InterruptionResultat[];
  commandes: Record<string, number>;
  noteHeures: string;
}
