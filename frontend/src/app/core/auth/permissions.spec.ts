import { Permissions, Role, pageAccueil, permissions, rolePrincipal, titreEspace } from './permissions';

/** Matrice des droits affichés par l'interface (les services vérifient la même chose côté serveur). */
describe('permissions', () => {
  const attendu: Record<Role, Permissions> = {
    ADMIN: { lireSupervision: true, lireAlertes: true, lireParc: true, gererParc: true, lireRegles: true, modifierRegles: true,
      agirSurAlertes: true, forcerPannes: true, envoyerCommandes: true, lireInterventions: true, gererInterventions: true, realiserInterventions: false, lireRapports: true, espaceFiliale: true,
      gererUtilisateurs: true, lirePredictions: true, gererIA: true, superviserTechnique: true, lireIncidents: true, gererIncidents: true, reglerSla: true, lireSla: true , lireCampagnes: true, gererCampagnes: true, lireStock: true, gererStock: true },
    OPERATEUR: { lireSupervision: true, lireAlertes: true, lireParc: true, gererParc: false, lireRegles: true, modifierRegles: false,
      agirSurAlertes: true, forcerPannes: true, envoyerCommandes: true, lireInterventions: true, gererInterventions: true, realiserInterventions: false, lireRapports: false, espaceFiliale: false,
      gererUtilisateurs: false, lirePredictions: true, gererIA: false, superviserTechnique: false, lireIncidents: true, gererIncidents: true, reglerSla: false, lireSla: true , lireCampagnes: true, gererCampagnes: false, lireStock: true, gererStock: true },
    RESPONSABLE_FILIALE: { lireSupervision: false, lireAlertes: true, lireParc: false, gererParc: false, lireRegles: false,
      modifierRegles: false, agirSurAlertes: false, forcerPannes: false, envoyerCommandes: false, lireInterventions: true, gererInterventions: false, realiserInterventions: false, lireRapports: false, espaceFiliale: true,
      gererUtilisateurs: false, lirePredictions: false, gererIA: false, superviserTechnique: false, lireIncidents: true, gererIncidents: false, reglerSla: false, lireSla: true , lireCampagnes: false, gererCampagnes: false, lireStock: false, gererStock: false },
    TECHNICIEN: { lireSupervision: true, lireAlertes: false, lireParc: false, gererParc: false, lireRegles: false, modifierRegles: false,
      agirSurAlertes: false, forcerPannes: false, envoyerCommandes: false, lireInterventions: true, gererInterventions: false, realiserInterventions: true, lireRapports: false, espaceFiliale: false,
      gererUtilisateurs: false, lirePredictions: true, gererIA: false, superviserTechnique: false, lireIncidents: true, gererIncidents: false, reglerSla: false, lireSla: false , lireCampagnes: false, gererCampagnes: false, lireStock: true, gererStock: false },
    DIRECTION: { lireSupervision: true, lireAlertes: true, lireParc: false, gererParc: false, lireRegles: false, modifierRegles: false,
      agirSurAlertes: false, forcerPannes: false, envoyerCommandes: false, lireInterventions: true, gererInterventions: false, realiserInterventions: false, lireRapports: true, espaceFiliale: true,
      gererUtilisateurs: false, lirePredictions: true, gererIA: false, superviserTechnique: false, lireIncidents: true, gererIncidents: false, reglerSla: false, lireSla: true , lireCampagnes: true, gererCampagnes: false, lireStock: true, gererStock: false },
  };

  for (const role of Object.keys(attendu) as Role[]) {
    it(`droits du rôle ${role}`, () => {
      expect(permissions([role])).toEqual(attendu[role]);
    });
  }

  it("sans rôle connu, on ne peut rien faire", () => {
    expect(Object.values(permissions([])).every((v) => v === false)).toBe(true);
  });

  it('les campagnes sont gérées par ADMIN et par le responsable TPUB seulement', () => {
    expect(permissions(['RESPONSABLE_FILIALE'], 'TPUB')).toMatchObject({ lireCampagnes: true, gererCampagnes: true });
    for (const filiale of ['AEROLINK', 'TPOT', null]) {
      expect(permissions(['RESPONSABLE_FILIALE'], filiale)).toMatchObject({ lireCampagnes: false, gererCampagnes: false });
    }
    expect(permissions(['OPERATEUR'], 'TPUB')).toMatchObject({ lireCampagnes: true, gererCampagnes: false });
    expect(permissions(['TECHNICIEN'], 'TPUB')).toMatchObject({ lireCampagnes: false, gererCampagnes: false });
  });

  it('le rôle affiché est le plus large', () => {
    expect(rolePrincipal(['TECHNICIEN', 'ADMIN'])).toBe('ADMIN');
    expect(rolePrincipal([])).toBeNull();
  });
  it("page d'accueil : mes interventions pour le technicien, tableau de bord pour la direction", () => {
    expect(pageAccueil(permissions(['TECHNICIEN']))).toBe('/mes-interventions');
    expect(pageAccueil(permissions(['DIRECTION']))).toBe('/tableau-de-bord');
    expect(pageAccueil(permissions(['RESPONSABLE_FILIALE']))).toBe('/mon-espace');
    for (const r of ['ADMIN', 'OPERATEUR'] as Role[]) {
      expect(pageAccueil(permissions([r]))).toBeNull();
    }
  });

  it("titre de l'espace selon la filiale", () => {
    expect(titreEspace('TPUB')).toBe('Mes écrans');
    expect(titreEspace('AXGEN')).toBe('Mon énergie');
    expect(titreEspace('TPOT')).toBe('Mes opérations');
    expect(titreEspace(null)).toBe('Mon espace');
  });
});
