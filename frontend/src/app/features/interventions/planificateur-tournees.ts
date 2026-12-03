import { Priorite, StatutIntervention } from '../../core/modeles';

/** Fuseau des jours de planification : celui des interventions côté serveur (jamais celui du navigateur). */
export const FUSEAU_PLANIFICATION = 'Africa/Tunis';

/** Jour (AAAA-MM-JJ) à Tunis pour un instant donné ; la Tunisie n'a pas d'heure d'été (UTC+1 toute l'année). */
export function jourTunis(instant: Date = new Date()): string {
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: FUSEAU_PLANIFICATION, year: 'numeric', month: '2-digit', day: '2-digit',
  }).format(instant);
}

export interface TacheTournee {
  id: number;
  porteurCode: string;
  titre: string;
  priorite: Priorite;
  datePrevue: string;
  statut: StatutIntervention;
  technicien: string | null;
  technicienNom: string | null;
}

export interface TechnicienTournee {
  identifiant: string;
  nom: string;
  /** Faux = compte désactivé : jamais proposé, et ses interventions sont signalées. Absent = actif. */
  actif?: boolean;
}

export interface PositionPorteurTournee {
  code: string;
  ville: string;
  latitude: number;
  longitude: number;
}

export interface EtapeTournee {
  intervention: TacheTournee;
  ville: string | null;
  distanceDepuisEtapePrecedenteKm: number | null;
  affectationSuggeree: boolean;
}

export interface TourneeTechnicien {
  technicien: TechnicienTournee;
  etapes: EtapeTournee[];
  distanceInterSitesKm: number;
  /** Charge réelle du jour avant la proposition : interventions du jour déjà assignées + interventions en cours. */
  chargeDuJourAvantPlanification: number;
}

export interface AffectationSuggeree {
  intervention: TacheTournee;
  technicien: TechnicienTournee;
}

/** Intervention du jour que la proposition ne traite pas : assignée à un technicien indisponible. */
export interface InterventionEcartee {
  intervention: TacheTournee;
  technicienIdentifiant: string;
  technicienNom: string | null;
  motif: 'TECHNICIEN_DESACTIVE' | 'TECHNICIEN_INCONNU';
}

export interface PlanTournees {
  tournees: TourneeTechnicien[];
  affectationsSuggerees: AffectationSuggeree[];
  sansTechnicienDisponible: TacheTournee[];
  ecartees: InterventionEcartee[];
  sansPosition: number;
}

const ORDRE_PRIORITE: Record<Priorite, number> = { URGENTE: 0, HAUTE: 1, NORMALE: 2, BASSE: 3 };
const RAYON_TERRE_KM = 6371;

/** Charge réelle d'un technicien le jour J : ses visites planifiées ce jour-là, plus tout ce qu'il a déjà en cours. */
export function chargeDuJour(interventions: TacheTournee[], identifiant: string, jour: string): number {
  return interventions.filter((i) => i.technicien === identifiant
    && ((i.statut === 'PLANIFIEE' && i.datePrevue === jour) || i.statut === 'EN_COURS')).length;
}

/**
 * Aide à la décision, pas une optimisation : propose l'affectation des interventions du jour non assignées au
 * technicien actif le moins chargé CE JOUR-LÀ, puis ordonne les visites par urgence et proximité à vol d'oiseau.
 * Les interventions assignées à un technicien désactivé ou inconnu ne sont pas ignorées : elles sont rendues
 * dans {@link PlanTournees.ecartees} pour qu'une personne les réaffecte.
 */
export function calculerPlanTournees(
  interventions: TacheTournee[],
  techniciens: TechnicienTournee[],
  positions: PositionPorteurTournee[],
  jour: string,
): PlanTournees {
  const lieux = new Map(positions.map((p) => [p.code, p]));
  const actifs = techniciens.filter((t) => t.actif !== false);
  const charge = new Map(actifs.map((t) => [t.identifiant, chargeDuJour(interventions, t.identifiant, jour)]));
  const duJour = interventions.filter((i) => i.datePrevue === jour && i.statut === 'PLANIFIEE');
  const affectationsSuggerees: AffectationSuggeree[] = [];
  const sansTechnicienDisponible: TacheTournee[] = [];
  const ecartees: InterventionEcartee[] = [];
  const tachesParTechnicien = new Map<string, { intervention: TacheTournee; suggeree: boolean }[]>();

  for (const i of duJour.filter((t) => !!t.technicien)) {
    if (!actifs.some((t) => t.identifiant === i.technicien)) {
      const connu = techniciens.find((t) => t.identifiant === i.technicien);
      ecartees.push({
        intervention: i, technicienIdentifiant: i.technicien!, technicienNom: connu?.nom ?? i.technicienNom,
        motif: connu ? 'TECHNICIEN_DESACTIVE' : 'TECHNICIEN_INCONNU',
      });
      continue;
    }
    tachesParTechnicien.set(i.technicien!, [...(tachesParTechnicien.get(i.technicien!) ?? []), { intervention: i, suggeree: false }]);
  }

  const nonAssignees = duJour.filter((i) => !i.technicien).sort(comparerUrgence);
  for (const intervention of nonAssignees) {
    const technicien = [...actifs].sort((a, b) => (charge.get(a.identifiant) ?? 0) - (charge.get(b.identifiant) ?? 0)
      || a.nom.localeCompare(b.nom, 'fr') || a.identifiant.localeCompare(b.identifiant))[0];
    if (!technicien) {
      sansTechnicienDisponible.push(intervention);
      continue;
    }
    charge.set(technicien.identifiant, (charge.get(technicien.identifiant) ?? 0) + 1);
    affectationsSuggerees.push({ intervention, technicien });
    tachesParTechnicien.set(technicien.identifiant, [
      ...(tachesParTechnicien.get(technicien.identifiant) ?? []), { intervention, suggeree: true },
    ]);
  }

  const parIdentifiant = new Map(actifs.map((t) => [t.identifiant, t]));
  const tournees = [...tachesParTechnicien.entries()].map(([identifiant, taches]) => {
    const ordonnees = ordonnerEtapes(taches, lieux);
    const etapes = ordonnees.map((etape, index) => ({
      intervention: etape.intervention,
      ville: lieux.get(etape.intervention.porteurCode)?.ville ?? null,
      distanceDepuisEtapePrecedenteKm: index === 0 ? null : etape.distanceKm,
      affectationSuggeree: etape.suggeree,
    }));
    return {
      technicien: parIdentifiant.get(identifiant)!,
      etapes,
      distanceInterSitesKm: arrondir(etapes.reduce((s, e) => s + (e.distanceDepuisEtapePrecedenteKm ?? 0), 0)),
      chargeDuJourAvantPlanification: chargeDuJour(interventions, identifiant, jour),
    };
  }).sort((a, b) => a.technicien.nom.localeCompare(b.technicien.nom, 'fr'));

  return {
    tournees,
    affectationsSuggerees,
    sansTechnicienDisponible,
    ecartees,
    sansPosition: duJour.filter((i) => !lieux.has(i.porteurCode)).length,
  };
}

function ordonnerEtapes(
  taches: { intervention: TacheTournee; suggeree: boolean }[],
  lieux: Map<string, PositionPorteurTournee>,
): { intervention: TacheTournee; suggeree: boolean; distanceKm: number | null }[] {
  const restantes = [...taches];
  const resultats: { intervention: TacheTournee; suggeree: boolean; distanceKm: number | null }[] = [];
  let precedente: PositionPorteurTournee | undefined;
  while (restantes.length) {
    const priorite = Math.min(...restantes.map((x) => ORDRE_PRIORITE[x.intervention.priorite]));
    const candidates = restantes.filter((x) => ORDRE_PRIORITE[x.intervention.priorite] === priorite);
    candidates.sort((a, b) => {
      const pa = lieux.get(a.intervention.porteurCode);
      const pb = lieux.get(b.intervention.porteurCode);
      const da = pa ? (precedente ? distanceKm(precedente, pa) : 0) : Number.POSITIVE_INFINITY;
      const db = pb ? (precedente ? distanceKm(precedente, pb) : 0) : Number.POSITIVE_INFINITY;
      return da - db || a.intervention.porteurCode.localeCompare(b.intervention.porteurCode);
    });
    const choisi = candidates[0];
    restantes.splice(restantes.indexOf(choisi), 1);
    const lieu = lieux.get(choisi.intervention.porteurCode);
    resultats.push({
      intervention: choisi.intervention,
      suggeree: choisi.suggeree,
      distanceKm: precedente && lieu ? distanceKm(precedente, lieu) : null,
    });
    precedente = lieu;
  }
  return resultats;
}

function comparerUrgence(a: TacheTournee, b: TacheTournee): number {
  return ORDRE_PRIORITE[a.priorite] - ORDRE_PRIORITE[b.priorite]
    || a.datePrevue.localeCompare(b.datePrevue)
    || a.porteurCode.localeCompare(b.porteurCode);
}

function distanceKm(a: PositionPorteurTournee, b: PositionPorteurTournee): number {
  const radians = (degres: number) => degres * Math.PI / 180;
  const dLat = radians(b.latitude - a.latitude);
  const dLon = radians(b.longitude - a.longitude);
  const latA = radians(a.latitude);
  const latB = radians(b.latitude);
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(latA) * Math.cos(latB) * Math.sin(dLon / 2) ** 2;
  return arrondir(2 * RAYON_TERRE_KM * Math.asin(Math.sqrt(h)));
}

function arrondir(n: number): number {
  return Math.round(n * 10) / 10;
}
