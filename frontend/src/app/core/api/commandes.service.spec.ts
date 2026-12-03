import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Commande, StatutCommande, libelleCommande } from '../modeles';
import { AuthService } from '../auth/auth.service';
import { authDeTest } from '../auth/auth.testing';
import { CommandesService } from './commandes.service';

function commande(id: number, statut: StatutCommande, code = 'TN-SOU-001'): Commande {
  return {
    id, porteurCode: code, type: 'MODE_ECONOMIE', parametres: { actif: true }, statut, auteur: 'admin',
    creeLe: '2026-10-30T10:00:00Z', dateEnvoi: null, dateAccuse: null, dateFin: null, message: null,
  };
}

describe('CommandesService', () => {
  let service: CommandesService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: authDeTest(['OPERATEUR']) }],
    });
    service = TestBed.inject(CommandesService);
    http = TestBed.inject(HttpTestingController);
    service.charger('TN-SOU-001');
    http.expectOne('/api/commandes?porteur=TN-SOU-001&limite=8').flush([commande(3, 'EXECUTEE')]);
  });

  it('ajoute les nouvelles commandes en tête et met à jour leur statut', () => {
    service.appliquer(commande(5, 'ENVOYEE'));
    service.appliquer(commande(5, 'ACCUSEE'));
    expect(service.parPorteur()['TN-SOU-001'].map((c) => `${c.id} ${c.statut}`)).toEqual(['5 ACCUSEE', '3 EXECUTEE']);
  });

  it("un message en retard ne fait pas reculer le statut (réponse du POST après l'accusé WebSocket)", () => {
    service.appliquer(commande(5, 'EXECUTEE'));
    service.appliquer(commande(5, 'ENVOYEE'));
    expect(service.parPorteur()['TN-SOU-001'][0].statut).toBe('EXECUTEE');
  });

  it('ignore les commandes des Porteurs non suivis', () => {
    service.appliquer(commande(9, 'ENVOYEE', 'TN-AUTRE'));
    expect(service.parPorteur()['TN-AUTRE']).toBeUndefined();
  });

  it('libellés des commandes', () => {
    expect(libelleCommande({ type: 'REDEMARRER_COEUR', parametres: { coeur: 'CAPTEURS' } })).toBe('Redémarrer les capteurs');
    expect(libelleCommande({ type: 'MODE_ECONOMIE', parametres: { actif: false } })).toBe('Désactiver le mode économie');
    expect(libelleCommande({ type: 'CHANGER_CONTENU_ECRAN', parametres: { contenuId: 'promo-ramadan' } }))
      .toBe('Afficher « Promotion Ramadan »');
  });
});
