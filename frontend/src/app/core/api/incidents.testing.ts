import { signal } from '@angular/core';
import { Observable, of } from 'rxjs';
import { Incident, SlaPriorite, SyntheseIncidents } from '../modeles';
import { FiltresIncidents, trierParUrgence } from './incidents.service';

/** Exemple d'incident pour les tests : Critique, ouvert à 10 h 00, acquittement attendu avant 10 h 15. */
export function incident(id: number, p: Partial<Incident> = {}): Incident {
  return {
    id, numero: `INC-${String(id).padStart(4, '0')}`, porteurCode: 'TN-SOU-001', statut: 'OUVERT', priorite: 'CRITIQUE',
    creeLe: '2026-11-04T10:00:00Z', debutSla: '2026-11-04T10:00:00Z',
    echeanceAcquittement: '2026-11-04T10:15:00Z', echeanceResolution: '2026-11-04T14:00:00Z',
    acquitteLe: null, acquittePar: null, resoluLe: null, resoluPar: null, commentaireResolution: null, clotureLe: null,
    reouvertures: 0, resolutionProposee: false, slaAcquittementRespecte: null, slaResolutionRespecte: null,
    restantAcquittementS: 600, restantResolutionS: 14400, escaladeMax: null, escaladeCycle: null, metriques: ['BATTERIE_PCT'], techniciens: [],
    alertes: [{
      alerteId: 41, regleNom: 'Batterie < 10 %', metrique: 'BATTERIE_PCT', severite: 'CRITIQUE', type: 'REGLE', statut: 'OUVERTE',
      message: 'Batterie à 8 %', ouverteLe: '2026-11-04T10:00:00Z', resolueLe: null, remplaceeParAlerteId: null,
    }],
    interventions: [],
    evenements: [{ instant: '2026-11-04T10:00:00Z', type: 'OUVERTURE', auteur: 'système', detail: 'Incident ouvert sur TN-SOU-001.' }],
    heureServeur: '2026-11-04T10:05:00Z', ...p,
  };
}

/** Doublure d'IncidentsService : données en mémoire, appels notés, sans HTTP ni WebSocket. */
export function incidentsDeTest(liste: Incident[] = [], sla: SlaPriorite[] = [
  { priorite: 'CRITIQUE', acquittementMinutes: 15, resolutionMinutes: 240 },
  { priorite: 'HAUTE', acquittementMinutes: 30, resolutionMinutes: 480 },
  { priorite: 'MOYENNE', acquittementMinutes: 120, resolutionMinutes: 1440 },
  { priorite: 'BASSE', acquittementMinutes: 480, resolutionMinutes: 4320 },
]) {
  const appels: string[] = [];
  const filtres: FiltresIncidents[] = [];
  const changer = (id: number, p: Partial<Incident>): Observable<Incident> => {
    const i = liste.find((x) => x.id === id) ?? incident(id);
    Object.assign(i, p);
    return of({ ...i });
  };
  const actifs = signal<Incident[]>(trierParUrgence(liste.filter((i) => ['OUVERT', 'ACQUITTE', 'EN_INTERVENTION'].includes(i.statut))));
  const maintenant = signal(Date.parse('2026-11-04T10:05:00Z'));
  return {
    appels, filtres, sla,
    actifs, notifications: signal([]), connecte: signal(true), probleme: signal(null), maintenant,
    nonAcquittes: signal(liste.filter((i) => i.statut === 'OUVERT').length),
    critiqueNonAcquitte: signal(false),
    demarrer: () => undefined,
    recharger: () => undefined,
    fermerNotification: () => undefined,
    restantS: (echeance: string) => Math.floor((Date.parse(echeance) - maintenant()) / 1000),
    restantAcquittementS: (i: Incident) => (i.restantAcquittementS === null ? null : Math.floor((Date.parse(i.echeanceAcquittement) - maintenant()) / 1000)),
    restantResolutionS: (i: Incident) => (i.restantResolutionS === null ? null : Math.floor((Date.parse(i.echeanceResolution) - maintenant()) / 1000)),
    lister: (f: FiltresIncidents = {}): Observable<Incident[]> => {
      filtres.push(f);
      return of(liste.filter((i) => (!f.statut || i.statut === f.statut) && (!f.priorite || i.priorite === f.priorite)
        && (!f.porteur || i.porteurCode === f.porteur) && (!f.actifs || ['OUVERT', 'ACQUITTE', 'EN_INTERVENTION'].includes(i.statut))));
    },
    detail: (id: number): Observable<Incident> => of({ ...(liste.find((i) => i.id === id) ?? incident(id)) }),
    synthese: (): Observable<SyntheseIncidents> => of({
      actifs: liste.length, aAcquitter: liste.filter((i) => i.statut === 'OUVERT').length, enRetard: 0, resolutionsProposees: 0,
      actifsParPriorite: { CRITIQUE: 1, HAUTE: 0, MOYENNE: 0, BASSE: 0 }, heureServeur: '2026-11-04T10:05:00Z',
    }),
    acquitter: (id: number) => {
      appels.push(`acquitter ${id}`);
      return changer(id, { statut: 'ACQUITTE', acquittePar: 'operateur', acquitteLe: '2026-11-04T10:06:00Z', restantAcquittementS: null });
    },
    resoudre: (id: number, commentaire: string) => {
      appels.push(`resoudre ${id} ${commentaire}`);
      return changer(id, { statut: 'RESOLU', resoluPar: 'operateur', commentaireResolution: commentaire, restantAcquittementS: null, restantResolutionS: null });
    },
    resolvables: () => of({ nombre: liste.filter((i) => i.resolutionProposee).length }),
    resoudreGroupe: (commentaire: string) => {
      appels.push(`resoudreGroupe ${commentaire}`);
      const concernes = liste.filter((i) => i.resolutionProposee);
      concernes.forEach((i) => Object.assign(i, { statut: 'RESOLU', resolutionProposee: false }));
      return of({ resolus: concernes.length });
    },
    commenter: (id: number, texte: string) => {
      appels.push(`commenter ${id} ${texte}`);
      return changer(id, {});
    },
    delaisSla: () => of(sla),
    modifierSla: (priorite: string, ack: number, res: number) => {
      appels.push(`sla ${priorite} ${ack} ${res}`);
      return of(sla.map((s) => (s.priorite === priorite ? { ...s, acquittementMinutes: ack, resolutionMinutes: res } : s)));
    },
  };
}
