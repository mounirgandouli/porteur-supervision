import { COULEURS_STATUT_AFFICHE, HistoriqueEquipement, LIBELLES_STATUT_AFFICHE, formaterDureeDemo, rangEquipement, statutAffiche, trierEquipements } from './modeles';

describe('statutAffiche', () => {
  it('un Porteur en maintenance hors ligne s\'affiche « En maintenance » en gris, pas « Hors ligne » en rouge', () => {
    const statut = statutAffiche({ statut: 'HORS_LIGNE', statutParc: 'EN_MAINTENANCE' });
    expect(statut).toBe('EN_MAINTENANCE');
    expect(LIBELLES_STATUT_AFFICHE[statut]).toBe('En maintenance');
    expect(COULEURS_STATUT_AFFICHE[statut]).toBe('#9aa8bd');
  });

  it('la maintenance l\'emporte aussi sur un état dégradé ou en service', () => {
    expect(statutAffiche({ statut: 'DEGRADE', statutParc: 'EN_MAINTENANCE' })).toBe('EN_MAINTENANCE');
    expect(statutAffiche({ statut: 'EN_SERVICE', statutParc: 'EN_MAINTENANCE' })).toBe('EN_MAINTENANCE');
  });

  it('hors maintenance, le statut technique est affiché tel quel', () => {
    expect(statutAffiche({ statut: 'HORS_LIGNE', statutParc: 'EN_SERVICE' })).toBe('HORS_LIGNE');
    expect(statutAffiche({ statut: 'DEGRADE', statutParc: 'EN_SERVICE' })).toBe('DEGRADE');
    expect(COULEURS_STATUT_AFFICHE.HORS_LIGNE).toBe('#f87171');
  });
});

describe('formaterDureeDemo', () => {
  it('convertit un nombre d\'envois en durée réelle selon la période du simulateur', () => {
    expect(formaterDureeDemo(20, 5)).toBe('100 secondes');
    expect(formaterDureeDemo(60, 5)).toBe('5 minutes');
    expect(formaterDureeDemo(180, 5)).toBe('15 minutes');
    expect(formaterDureeDemo(720, 5)).toBe('1 heure');
    expect(formaterDureeDemo(20, 10)).toBe('200 secondes');
    expect(formaterDureeDemo(720, 10)).toBe('2 heures');
  });
});

describe('trierEquipements', () => {
  const eq = (domaine: string, surcharge: Partial<HistoriqueEquipement>) => ({
    porteurCode: 'P', domaine, referenceInstallee: 'R', numeroSerieInstalle: 'S', dateInstallation: null, signalements: 0,
    reparationsNecessaires: 0, dernierSignalement: null, remplacementRecommande: false, recommandation: '',
    etatSuivi: 'SUIVI_NORMAL', interventionSuiviId: null, historique: [], ...surcharge,
  }) as HistoriqueEquipement;

  it('actions d\'abord, non inventorié avec défauts ensuite, suivis en cours, suivi normal, résolus en dernier', () => {
    const liste = [
      eq('RESEAU', { etatSuivi: 'RESOLUE' }),
      eq('METEO', {}),
      eq('ENERGIE', { inventorie: false, signalements: 1 }),
      eq('ECRAN', { remplacementRecommande: true, etatSuivi: 'REOUVERTE' }),
      eq('X1', { etatSuivi: 'EN_COURS', remplacementRecommande: true }),
      eq('X2', { remplacementRecommande: true, etatSuivi: 'A_TRAITER' }),
    ];
    expect(trierEquipements(liste).map((e) => e.domaine)).toEqual(['ECRAN', 'X2', 'ENERGIE', 'X1', 'METEO', 'RESEAU']);
  });

  it('est stable à rang égal et ne modifie pas la liste reçue', () => {
    const liste = [eq('A', {}), eq('B', {}), eq('C', {})];
    expect(trierEquipements(liste).map((e) => e.domaine)).toEqual(['A', 'B', 'C']);
    expect(liste.map((e) => e.domaine)).toEqual(['A', 'B', 'C']);
  });

  it('un équipement sans le champ inventorie (ancienne réponse) est traité comme inventorié', () => {
    expect(rangEquipement(eq('ECRAN', { signalements: 3 }))).toBe(3);
  });
});
