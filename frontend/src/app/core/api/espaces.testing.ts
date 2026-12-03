import { Observable, of } from 'rxjs';
import { Espace, FiltresRapport, RapportHebdomadaire } from '../modeles';
import { FormatExport } from './rapports.service';

/** Espace « Mes écrans » de TPUB pour les tests. */
export function espaceDeTest(p: Partial<Espace> = {}): Espace {
  return {
    filiale: 'TPUB', espace: 'ECRANS', titre: 'Mes écrans', periode: '7 derniers jours (24/10/2026 au 30/10/2026)',
    debut: '2026-10-23T23:00:00Z', fin: '2026-10-30T12:00:00Z', genereLe: '2026-10-30T12:00:00Z',
    synthese: ['25 écrans sur 26 fonctionnent.', 'TN-BIZ-003 (Bizerte) est éteint depuis 10 min, une intervention est planifiée.'],
    recommandation: 'Aucune action nécessaire : vos écrans tiennent l\'objectif.',
    chiffres: [
      { cle: 'ecrans-allumes', libelle: 'Écrans allumés', valeur: 25, texte: '25 sur 26', unite: '', precedent: null,
        tendance: 'INCONNUE', sens: 'HAUSSE', objectif: 98, objectifTexte: 'au moins 98 %', atteint: false,
        explication: 'Écrans qui affichent en ce moment' },
      { cle: 'disponibilite', libelle: "Temps d'écran allumé", valeur: 97.6, texte: '97,6 %', unite: '%', precedent: 95,
        tendance: 'HAUSSE', sens: 'HAUSSE', objectif: 98, objectifTexte: 'au moins 98 %', atteint: false,
        explication: 'Part du temps où vos écrans étaient allumés' },
      { cle: 'audience', libelle: 'Personnes autour de vos écrans', valeur: 14, texte: '14', unite: '', precedent: 16,
        tendance: 'BAISSE', sens: 'HAUSSE', objectif: null, objectifTexte: null, atteint: null, explication: '' },
    ],
    carte: [
      { code: 'TN-BIZ-003', ville: 'Bizerte', latitude: 37.27, longitude: 9.87, etat: 'PROBLEME', libelle: 'Éteint depuis 10 min' },
      { code: 'TN-TUN-001', ville: 'Tunis', latitude: 36.8, longitude: 10.18, etat: 'OK', libelle: 'Allumé · Campagne standard' },
    ],
    porteurs: {
      colonnes: [{ cle: 'ecran', libelle: 'Écran' }, { cle: 'contenu', libelle: 'Contenu affiché' }],
      lignes: [
        { code: 'TN-BIZ-003', ville: 'Bizerte', etat: 'PROBLEME', valeurs: { ecran: 'Éteint depuis 10 min', contenu: 'Campagne standard' } },
        { code: 'TN-TUN-001', ville: 'Tunis', etat: 'OK', valeurs: { ecran: 'Allumé', contenu: 'Promotion Ramadan' } },
      ],
    },
    graphiques: [
      { titre: "Temps d'écran allumé", type: 'COURBES', unite: '%', categories: ['29/10', '30/10'],
        series: [{ nom: 'Écrans allumés', valeurs: [96, 97.6] }] },
      { titre: 'Audience par ville', type: 'BARRES', unite: 'personnes', categories: ['Bizerte', 'Tunis'],
        series: [{ nom: 'Personnes', valeurs: [8, 20] }] },
    ],
    incidents: [
      { debut: '2026-10-30T11:50:00Z', fin: null, code: 'TN-BIZ-003', ville: 'Bizerte', description: 'Écran éteint',
        gravite: 'importante', duree: 'depuis 10 min', etat: 'en attente' },
    ],
    details: [
      { titre: "Temps d'écran éteint par Porteur", colonnes: ['Porteur', 'Ville', 'Écran éteint'], lignes: [['TN-BIZ-003', 'Bizerte', '10 min']] },
    ],
    ...p,
  };
}

/** Doublure d'EspacesService : espace fixe, demandes et téléchargements notés, sans HTTP. */
export function espacesDeTest(espace: Espace = espaceDeTest(), hebdomadaires: RapportHebdomadaire[] = []) {
  const demandes: { filtres: FiltresRapport; filiale: string | null }[] = [];
  const exports: { format: FormatExport; filtres: FiltresRapport; filiale: string | null }[] = [];
  const telechargements: { id: number; format: FormatExport }[] = [];
  return {
    demandes,
    exports,
    telechargements,
    espace: (filtres: FiltresRapport, filiale: string | null = null): Observable<Espace> => {
      demandes.push({ filtres: { ...filtres }, filiale });
      return of(espace);
    },
    exporter: (format: FormatExport, filtres: FiltresRapport, filiale: string | null = null): Observable<string> => {
      exports.push({ format, filtres: { ...filtres }, filiale });
      return of(`rapport.${format}`);
    },
    hebdomadaires: (): Observable<RapportHebdomadaire[]> => of(hebdomadaires),
    telechargerHebdomadaire: (id: number, format: FormatExport): Observable<string> => {
      telechargements.push({ id, format });
      return of(`rapport-hebdo.${format}`);
    },
  };
}
