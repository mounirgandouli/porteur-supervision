import { Observable, of } from 'rxjs';
import { FiltresRapport, Indicateurs } from '../modeles';
import { FormatExport } from './rapports.service';

/** Indicateurs complets (ADMIN / DIRECTION) pour les tests ; un responsable reçoit une copie sans certaines sections. */
export function indicateursDeTest(p: Partial<Indicateurs> = {}): Indicateurs {
  return {
    periode: { code: 'SEPT_JOURS', libelle: '7 derniers jours (24/10/2026 au 30/10/2026)', debut: '2026-10-23T23:00:00Z', fin: '2026-10-30T12:00:00Z' },
    ville: null, type: null, villes: ['Sousse', 'Tunis'], types: ['A', 'D'], filiale: null,
    sections: ['DISPONIBILITE', 'DISPONIBILITE_RESEAU', 'DISPONIBILITE_ECRANS', 'ENERGIE', 'ALERTES', 'COMMANDES', 'INTERVENTIONS', 'AUDIENCE'],
    nombrePorteurs: 2, genereLe: '2026-10-30T12:00:00Z',
    disponibilite: {
      tauxEnService: 87.5, tauxDegrade: 12.5, tauxReseau: 100, tauxEcrans: 75,
      parVille: [{ libelle: 'Sousse', enService: 75, reseau: 100, ecrans: 75 }, { libelle: 'Tunis', enService: 100, reseau: 100, ecrans: null }],
      evolution: [{ libelle: '29/10', enService: 90, reseau: 100, ecrans: 80 }, { libelle: '30/10', enService: 87.5, reseau: 100, ecrans: 75 }],
      parPorteur: [{ code: 'TN-SOU-001', ville: 'Sousse', type: 'A', enService: 75, degrade: 25, reseau: 100, ecrans: 75 }],
    },
    energie: {
      solaireKwh: 7.1, eolienKwh: 2.4, productionKwh: 9.5, consommationKwh: 4.8, bilanKwh: 4.8,
      evolution: [{ libelle: '29/10', solaireKwh: 3, eolienKwh: 1, consommationKwh: 2 }, { libelle: '30/10', solaireKwh: 4.1, eolienKwh: 1.4, consommationKwh: 2.8 }],
      parVille: [{ ville: 'Sousse', productionKwh: 7.1, consommationKwh: 3.6, bilanKwh: 3.5 }],
    },
    alertes: {
      total: 2, parSeverite: { CRITIQUE: 1, MAJEURE: 1, MINEURE: 0 }, parFiliale: { TPUB: 1, AEROLINK: 0, SPH_AIR: 1, AXGEN: 1 },
      delaiMoyenAcquittementMin: 10, delaiMoyenResolutionMin: 30,
      evolution: [{ libelle: '29/10', valeur: 0 }, { libelle: '30/10', valeur: 2 }],
    },
    commandes: {
      total: 4, terminees: 3, tauxReussite: 33.3,
      parType: [{ type: 'REDEMARRER_COEUR', total: 2, executees: 1, echouees: 1, expirees: 0, enCours: 0, tauxReussite: 50 }],
    },
    interventions: {
      total: 2, parStatut: { PLANIFIEE: 1, EN_COURS: 0, TERMINEE: 1, ANNULEE: 0 }, delaiMoyenResolutionH: 1.5,
      parTechnicien: [{ technicien: 'technicien', nom: 'Tarek Technicien', total: 1, terminees: 1, delaiMoyenResolutionH: 1.5 }],
    },
    audience: {
      moyenneSimultanee: 14,
      parVille: [{ libelle: 'Sousse', valeur: 10 }, { libelle: 'Tunis', valeur: 4 }],
      parHeure: Array.from({ length: 24 }, (_, h) => ({ libelle: `${String(h).padStart(2, '0')}h`, valeur: h < 6 ? 2 : 14 })),
    },
    ...p,
  };
}

/** Doublure de RapportsService : indicateurs fixes, filtres et exports notés, sans HTTP. */
export function rapportsDeTest(indicateurs: Indicateurs = indicateursDeTest()) {
  const demandes: FiltresRapport[] = [];
  const exports: { format: FormatExport; filtres: FiltresRapport }[] = [];
  return {
    demandes,
    exports,
    indicateurs: (f: FiltresRapport): Observable<Indicateurs> => {
      demandes.push({ ...f });
      return of(indicateurs);
    },
    exporter: (format: FormatExport, f: FiltresRapport): Observable<string> => {
      exports.push({ format, filtres: { ...f } });
      return of(`rapport.${format}`);
    },
  };
}
