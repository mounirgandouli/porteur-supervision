import { Observable, of } from 'rxjs';
import { HistoriqueEquipement, Intervention, NouvelleIntervention, Technicien } from '../modeles';
import { FiltresInterventions } from './interventions.service';

/** Exemple d'intervention pour les tests. */
export function intervention(id: number, p: Partial<Intervention> = {}): Intervention {
  return {
    id, porteurCode: 'TN-SOU-001', alerteId: null, alerteMetrique: null, commandeId: null, titre: 'Batterie défectueuse',
    description: null, priorite: 'HAUTE', technicien: 'technicien', technicienNom: 'Tarek Technicien',
    datePrevue: '2026-10-30', statut: 'PLANIFIEE', creeLe: '2026-10-30T10:00:00Z', createur: 'operateur',
    dateDebut: null, dateFin: null, rapport: null, motifAnnulation: null, ...p,
  };
}

/** Doublure d'InterventionsService : données en mémoire, appels notés, sans HTTP. */
export function interventionsDeTest(liste: Intervention[] = [], historique: HistoriqueEquipement[] = [],
  techniciens: Technicien[] = [
    { id: 'id-t', identifiant: 'technicien', nom: 'Tarek Technicien' },
    { id: 'id-a', identifiant: 'amel.tech', nom: 'Amel Ben Ali' },
  ]) {
  const appels: string[] = [];
  let appelsHistorique = 0;
  const filtres: FiltresInterventions[] = [];
  const crees: NouvelleIntervention[] = [];
  const changer = (id: number, p: Partial<Intervention>): Observable<Intervention> => {
    const i = liste.find((x) => x.id === id) ?? intervention(id);
    Object.assign(i, p);
    return of({ ...i });
  };
  return {
    appels,
    get appelsHistorique() { return appelsHistorique; },
    filtres,
    crees,
    lister: (f: FiltresInterventions = {}): Observable<Intervention[]> => {
      filtres.push(f);
      return of(liste.filter((i) => (!f.porteur || i.porteurCode === f.porteur) && (!f.datePrevue || i.datePrevue === f.datePrevue)
        && (!f.statut || i.statut === f.statut)));
    },
    historiqueEquipements: () => { appelsHistorique++; return of(historique); },
    creer: (d: NouvelleIntervention): Observable<Intervention> => {
      crees.push(d);
      return of(intervention(99, { ...d, statut: 'PLANIFIEE' } as Partial<Intervention>));
    },
    assigner: (id: number, technicien: string) => {
      appels.push(`assigner ${id} ${technicien}`);
      return changer(id, { technicien });
    },
    demarrer: (id: number) => {
      appels.push(`demarrer ${id}`);
      return changer(id, { statut: 'EN_COURS' });
    },
    terminer: (id: number, rapport: string, _resultats?: unknown, _pieces?: unknown, piecesUtilisees: { reference: string; quantite: number }[] = []) => {
      appels.push(`terminer ${id} ${rapport}` + (piecesUtilisees.length ? ` | ${piecesUtilisees.map((p) => p.quantite + ' ' + p.reference).join(', ')}` : ''));
      return changer(id, { statut: 'TERMINEE', rapport });
    },
    annuler: (id: number, motif: string | null) => {
      appels.push(`annuler ${id} ${motif}`);
      return changer(id, { statut: 'ANNULEE', motifAnnulation: motif });
    },
    techniciens: (): Observable<Technicien[]> => of(techniciens),
  };
}
