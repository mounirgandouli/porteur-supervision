import {
  calculerPlanTournees, chargeDuJour, jourTunis, PositionPorteurTournee, TacheTournee, TechnicienTournee,
} from './planificateur-tournees';

const jour = '2026-11-03';
const techniciens: TechnicienTournee[] = [
  { identifiant: 'tarek', nom: 'Tarek' },
  { identifiant: 'amel', nom: 'Amel' },
];
const positions: PositionPorteurTournee[] = [
  { code: 'TN-TUN-001', ville: 'Tunis', latitude: 36.8065, longitude: 10.1815 },
  { code: 'TN-SOU-001', ville: 'Sousse', latitude: 35.8256, longitude: 10.636 },
  { code: 'TN-MON-001', ville: 'Monastir', latitude: 35.7643, longitude: 10.8113 },
];

function tache(id: number, p: Partial<TacheTournee> = {}): TacheTournee {
  return { id, porteurCode: 'TN-SOU-001', titre: `Visite ${id}`, priorite: 'NORMALE', datePrevue: jour,
    statut: 'PLANIFIEE', technicien: null, technicienNom: null, ...p };
}

describe('calculerPlanTournees', () => {
  it('propose les urgences en premier et ordonne ensuite les arrêts proches', () => {
    const resultat = calculerPlanTournees([
      tache(1, { porteurCode: 'TN-TUN-001', priorite: 'NORMALE', technicien: 'tarek' }),
      tache(2, { porteurCode: 'TN-SOU-001', priorite: 'URGENTE', technicien: 'tarek' }),
      tache(3, { porteurCode: 'TN-MON-001', priorite: 'NORMALE', technicien: 'tarek' }),
    ], techniciens, positions, jour);

    expect(resultat.tournees[0].etapes.map((e) => e.intervention.id)).toEqual([2, 3, 1]);
    expect(resultat.tournees[0].etapes[0].distanceDepuisEtapePrecedenteKm).toBeNull();
    expect(resultat.tournees[0].etapes[1].distanceDepuisEtapePrecedenteKm).toBeGreaterThan(0);
  });

  it('suggère les non assignées au technicien le moins chargé le jour même, sans les affecter', () => {
    const resultat = calculerPlanTournees([
      tache(1, { porteurCode: 'TN-TUN-001', technicien: 'tarek', statut: 'PLANIFIEE' }),
      tache(2, { porteurCode: 'TN-MON-001', technicien: 'tarek', statut: 'EN_COURS', datePrevue: '2026-11-02' }),
      tache(3, { porteurCode: 'TN-SOU-001' }),
    ], techniciens, positions, jour);

    expect(resultat.affectationsSuggerees).toEqual([{ intervention: tache(3), technicien: techniciens[1] }]);
    expect(resultat.tournees.find((t) => t.technicien.identifiant === 'amel')?.etapes[0].affectationSuggeree).toBe(true);
    // une visite du jour + une intervention en cours un autre jour = 2
    expect(resultat.tournees.find((t) => t.technicien.identifiant === 'tarek')?.chargeDuJourAvantPlanification).toBe(2);
  });

  it('isole les interventions d’un autre jour et signale une position absente', () => {
    const resultat = calculerPlanTournees([
      tache(1, { porteurCode: 'TN-UNK-001' }),
      tache(2, { datePrevue: '2026-11-04' }),
    ], techniciens, positions, jour);
    expect(resultat.sansPosition).toBe(1);
    expect(resultat.tournees.flatMap((t) => t.etapes).map((e) => e.intervention.id)).toEqual([1]);
    expect(resultat.tournees[0].etapes[0].distanceDepuisEtapePrecedenteKm).toBeNull();
  });

  describe('interventions écartées', () => {
    it('compte et décrit une intervention assignée à un technicien absent de l’annuaire', () => {
      const resultat = calculerPlanTournees([
        tache(1, { technicien: 'parti', technicienNom: 'Parti Ailleurs' }),
        tache(2, { technicien: 'tarek' }),
      ], techniciens, positions, jour);

      expect(resultat.ecartees.length).toBe(1);
      expect(resultat.ecartees[0]).toEqual({
        intervention: tache(1, { technicien: 'parti', technicienNom: 'Parti Ailleurs' }),
        technicienIdentifiant: 'parti', technicienNom: 'Parti Ailleurs', motif: 'TECHNICIEN_INCONNU',
      });
      expect(resultat.tournees.flatMap((t) => t.etapes).map((e) => e.intervention.id)).toEqual([2]);
    });

    it('écarte aussi un technicien désactivé, sans jamais le proposer', () => {
      const avecDesactive: TechnicienTournee[] = [...techniciens, { identifiant: 'ancien', nom: 'Ancien', actif: false }];
      const resultat = calculerPlanTournees([
        tache(1, { technicien: 'ancien' }),
        tache(2), tache(3), tache(4),
      ], avecDesactive, positions, jour);

      expect(resultat.ecartees.map((e) => [e.intervention.id, e.motif, e.technicienNom]))
        .toEqual([[1, 'TECHNICIEN_DESACTIVE', 'Ancien']]);
      expect(resultat.affectationsSuggerees.map((a) => a.technicien.identifiant)).not.toContain('ancien');
      expect(resultat.tournees.map((t) => t.technicien.identifiant)).not.toContain('ancien');
    });

    it('n’écarte rien quand tout le monde est disponible', () => {
      const resultat = calculerPlanTournees([tache(1, { technicien: 'tarek' }), tache(2)], techniciens, positions, jour);
      expect(resultat.ecartees).toEqual([]);
    });

    it('ne compte pas les interventions d’un autre jour ni déjà démarrées ou terminées', () => {
      const resultat = calculerPlanTournees([
        tache(1, { technicien: 'parti', datePrevue: '2026-11-04' }),
        tache(2, { technicien: 'parti', statut: 'TERMINEE' }),
        tache(3, { technicien: 'parti', statut: 'ANNULEE' }),
      ], techniciens, positions, jour);
      expect(resultat.ecartees).toEqual([]);
    });

    it('garde les non assignées sans technicien disponible au lieu de les perdre', () => {
      const resultat = calculerPlanTournees([tache(1), tache(2, { technicien: 'parti' })],
        [{ identifiant: 'ancien', nom: 'Ancien', actif: false }], positions, jour);
      expect(resultat.sansTechnicienDisponible.map((i) => i.id)).toEqual([1]);
      expect(resultat.ecartees.map((e) => e.intervention.id)).toEqual([2]);
      expect(resultat.tournees).toEqual([]);
    });
  });

  describe('charge réelle du jour', () => {
    it('compte les visites du jour et les interventions en cours, pas les visites d’un autre jour', () => {
      const liste = [
        tache(1, { technicien: 'tarek' }),
        tache(2, { technicien: 'tarek', datePrevue: '2026-11-10' }),
        tache(3, { technicien: 'tarek', statut: 'EN_COURS', datePrevue: '2026-11-01' }),
        tache(4, { technicien: 'tarek', statut: 'TERMINEE' }),
        tache(5, { technicien: 'amel' }),
      ];
      expect(chargeDuJour(liste, 'tarek', jour)).toBe(2);
      expect(chargeDuJour(liste, 'amel', jour)).toBe(1);
      expect(chargeDuJour(liste, 'personne', jour)).toBe(0);
    });

    it('équilibre sur le jour : un gros retard d’autres jours ne détourne pas les visites du jour', () => {
      const retard = Array.from({ length: 6 }, (_, k) =>
        tache(100 + k, { technicien: 'tarek', datePrevue: '2026-11-20' }));
      const resultat = calculerPlanTournees([...retard, tache(1), tache(2)], techniciens, positions, jour);
      // l’ancien calcul (toutes les ouvertes) aurait tout donné à Amel ; ici Amel et Tarek se partagent le jour
      const parTechnicien = resultat.affectationsSuggerees.map((a) => a.technicien.identifiant).sort();
      expect(parTechnicien).toEqual(['amel', 'tarek']);
    });

    it('répartit en tenant compte des suggestions déjà faites', () => {
      const resultat = calculerPlanTournees([tache(1), tache(2), tache(3), tache(4)], techniciens, positions, jour);
      const nombre = (id: string) => resultat.affectationsSuggerees.filter((a) => a.technicien.identifiant === id).length;
      expect(nombre('amel')).toBe(2);
      expect(nombre('tarek')).toBe(2);
    });
  });
});

describe('jourTunis', () => {
  it('renvoie le jour de Tunis (UTC+1), pas celui de UTC ni du navigateur', () => {
    expect(jourTunis(new Date('2026-11-03T12:00:00Z'))).toBe('2026-11-03');
    // 23 h 30 UTC = 00 h 30 le lendemain à Tunis
    expect(jourTunis(new Date('2026-11-03T23:30:00Z'))).toBe('2026-11-04');
    // 22 h 59 UTC = 23 h 59 à Tunis : encore le même jour
    expect(jourTunis(new Date('2026-11-03T22:59:00Z'))).toBe('2026-11-03');
  });

  it('ne dépend pas de l’heure d’été européenne (la Tunisie n’en a pas)', () => {
    expect(jourTunis(new Date('2026-07-15T22:30:00Z'))).toBe('2026-07-15'); // 23 h 30 à Tunis en juillet
    expect(jourTunis(new Date('2026-07-15T23:30:00Z'))).toBe('2026-07-16');
  });

  it('renvoie un format AAAA-MM-JJ', () => {
    expect(jourTunis()).toMatch(/^\d{4}-\d{2}-\d{2}$/);
  });
});
