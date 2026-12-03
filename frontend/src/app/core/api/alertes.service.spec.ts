import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { Alerte, Severite, StatutAlerte } from '../modeles';
import { AuthService } from '../auth/auth.service';
import { authDeTest } from '../auth/auth.testing';
import { AlertesService, listerPorteurs, resumerNotification } from './alertes.service';

function alerte(id: number, severite: Severite = 'CRITIQUE', statut: StatutAlerte = 'OUVERTE'): Alerte {
  return {
    id, porteurCode: `TN-SOU-${String(id).padStart(3, '0')}`, regleId: 5, regleNom: 'Porteur hors ligne',
    metrique: 'HORS_LIGNE', severite, statut, message: 'Porteur hors ligne', valeurDeclenchement: 1, derniereValeur: 1,
    ouverteAt: '2026-10-30T09:00:00Z', acquitteeAt: null, resolueAt: null, clotureeAt: null,
    resolutionAutomatique: false, commentaireResolution: null,
  };
}

describe('AlertesService – notifications', () => {
  let service: AlertesService;

  beforeEach(() => {
    jest.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: authDeTest(['OPERATEUR']) }],
    });
    service = TestBed.inject(AlertesService);
  });

  afterEach(() => jest.useRealTimers());

  it('regroupe une rafale de 27 alertes en une seule notification', () => {
    for (let id = 1; id <= 27; id++) {
      service.traiterEvenement({ type: 'NOUVELLE', alerte: alerte(id) });
    }
    expect(service.notifications()).toHaveLength(0); // fenêtre de regroupement en cours

    jest.advanceTimersByTime(1000);

    expect(service.notifications()).toHaveLength(1);
    expect(service.notifications()[0].alertes).toHaveLength(27);
    expect(resumerNotification(service.notifications()[0].alertes).titre).toBe('27 nouvelles alertes critiques');
    expect(service.actives()).toHaveLength(27);
  });

  it('une alerte isolée garde sa notification individuelle', () => {
    service.traiterEvenement({ type: 'NOUVELLE', alerte: alerte(1, 'MAJEURE') });
    jest.advanceTimersByTime(1000);
    expect(service.notifications()).toHaveLength(1);
    expect(resumerNotification(service.notifications()[0].alertes).titre).toBe('Nouvelle alerte majeure');
  });

  it('une rafale arrivant juste après complète la notification affichée', () => {
    service.traiterEvenement({ type: 'NOUVELLE', alerte: alerte(1) });
    jest.advanceTimersByTime(1000);
    jest.advanceTimersByTime(2000);
    service.traiterEvenement({ type: 'NOUVELLE', alerte: alerte(2) });
    service.traiterEvenement({ type: 'NOUVELLE', alerte: alerte(3, 'MAJEURE') });
    jest.advanceTimersByTime(1000);

    expect(service.notifications()).toHaveLength(1);
    const resume = resumerNotification(service.notifications()[0].alertes);
    expect(resume.titre).toBe('3 nouvelles alertes');
    expect(resume.repartition).toBe('2 critiques · 1 majeure');
    expect(resume.severite).toBe('CRITIQUE');
  });

  it('une alerte résolue ou acquittée sort de la notification, qui disparaît si elle est vide', () => {
    service.traiterEvenement({ type: 'NOUVELLE', alerte: alerte(1) });
    service.traiterEvenement({ type: 'NOUVELLE', alerte: alerte(2) });
    jest.advanceTimersByTime(1000);

    service.traiterEvenement({ type: 'MISE_A_JOUR', alerte: alerte(1, 'CRITIQUE', 'RESOLUE') });
    expect(service.notifications()[0].alertes.map((a) => a.id)).toEqual([2]);

    service.traiterEvenement({ type: 'MISE_A_JOUR', alerte: alerte(2, 'CRITIQUE', 'ACQUITTEE') });
    expect(service.notifications()).toHaveLength(0);
    expect(service.actives().map((a) => a.id)).toEqual([2]);
  });

  it('la notification se ferme seule au bout de 10 s', () => {
    service.traiterEvenement({ type: 'NOUVELLE', alerte: alerte(1) });
    jest.advanceTimersByTime(1000);
    jest.advanceTimersByTime(10000);
    expect(service.notifications()).toHaveLength(0);
  });

  it('liste les Porteurs concernés de façon lisible', () => {
    expect(listerPorteurs([alerte(1), alerte(2)])).toBe('TN-SOU-001, TN-SOU-002');
    expect(listerPorteurs([1, 2, 3, 4, 5].map((id) => alerte(id)))).toBe('TN-SOU-001, TN-SOU-002, TN-SOU-003 et 2 autres');
    expect(listerPorteurs([1, 2, 3, 4].map((id) => alerte(id)))).toBe('TN-SOU-001, TN-SOU-002, TN-SOU-003 et 1 autre');
  });
});
