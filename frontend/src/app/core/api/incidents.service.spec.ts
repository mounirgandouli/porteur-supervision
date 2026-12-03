import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { AuthService } from '../auth/auth.service';
import { authDeTest } from '../auth/auth.testing';
import { MessageIncident } from '../modeles';
import { incident } from './incidents.testing';
import { IncidentsService, trierParUrgence } from './incidents.service';

describe('IncidentsService', () => {
  let service: IncidentsService;
  let http: HttpTestingController;

  beforeEach(() => {
    jest.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: authDeTest(['OPERATEUR']) }],
    });
    service = TestBed.inject(IncidentsService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    service.arreter();
    jest.useRealTimers();
  });

  const message = (type: MessageIncident['type'], i = incident(1), texte: string | null = null): MessageIncident =>
    ({ type, incident: i, message: texte });

  it('trie par priorité, puis les ouverts avant les autres, puis par échéance', () => {
    const tries = trierParUrgence([
      incident(1, { priorite: 'BASSE' }),
      incident(2, { priorite: 'CRITIQUE', statut: 'ACQUITTE' }),
      incident(3, { priorite: 'CRITIQUE', statut: 'OUVERT', echeanceAcquittement: '2026-11-04T10:30:00Z' }),
      incident(4, { priorite: 'CRITIQUE', statut: 'OUVERT', echeanceAcquittement: '2026-11-04T10:10:00Z' }),
      incident(5, { priorite: 'HAUTE' }),
    ]);
    expect(tries.map((i) => i.id)).toEqual([4, 3, 2, 5, 1]);
  });

  it("un message d'incident met à jour la liste sans notification", () => {
    service.traiterMessage(message('INCIDENT', incident(1)));
    service.traiterMessage(message('INCIDENT', incident(2, { priorite: 'HAUTE' })));
    expect(service.actifs().map((i) => i.id)).toEqual([1, 2]);
    expect(service.notifications()).toHaveLength(0);
    expect(service.nonAcquittes()).toBe(2);
    expect(service.critiqueNonAcquitte()).toBe(true);
  });

  it('un incident acquitté reste actif mais ne compte plus à acquitter ; un incident résolu quitte la liste', () => {
    service.traiterMessage(message('INCIDENT', incident(1)));
    service.traiterMessage(message('INCIDENT', incident(1, { statut: 'ACQUITTE' })));
    expect(service.actifs()).toHaveLength(1);
    expect(service.nonAcquittes()).toBe(0);
    service.traiterMessage(message('INCIDENT', incident(1, { statut: 'RESOLU' })));
    expect(service.actifs()).toHaveLength(0);
  });

  it('un rappel ou une escalade crée une notification qui se ferme seule', () => {
    service.traiterMessage(message('RAPPEL', incident(7), "Rappel : l'incident INC-0007 (Critique) sur TN-SOU-001 n'est pas encore acquitté."));
    service.traiterMessage(message('ESCALADE_1', incident(7), 'Escalade niveau 1 : …'));
    expect(service.notifications()).toHaveLength(2);
    expect(service.notifications()[1]).toMatchObject({ niveau: 'RAPPEL', numero: 'INC-0007', incidentId: 7 });
    jest.advanceTimersByTime(20000);
    expect(service.notifications()).toHaveLength(0);
  });

  it('garde au plus quatre notifications', () => {
    for (let i = 1; i <= 6; i++) {
      service.traiterMessage(message('ESCALADE_1', incident(i), `n° ${i}`));
    }
    expect(service.notifications()).toHaveLength(4);
    expect(service.notifications()[0].incidentId).toBe(6);
  });

  it("fermer une notification l'enlève", () => {
    service.traiterMessage(message('RAPPEL', incident(1), 'r'));
    service.fermerNotification(service.notifications()[0].id);
    expect(service.notifications()).toHaveLength(0);
  });

  it("le compteur décompte à l'heure du serveur, pas à celle du navigateur", () => {
    jest.setSystemTime(Date.parse('2026-11-04T12:00:00Z')); // navigateur 2 h en avance sur le serveur
    service.detail(1).subscribe();
    http.expectOne('/api/incidents/1').flush(incident(1, { heureServeur: '2026-11-04T10:05:00Z' }));
    service.maintenant.set(Date.now());
    // 10 h 05 côté serveur, échéance 10 h 15 : 10 minutes restantes
    expect(service.restantS('2026-11-04T10:15:00Z')).toBe(600);
    jest.setSystemTime(Date.now() + 1000);
    service.maintenant.set(Date.now());
    expect(service.restantS('2026-11-04T10:15:00Z')).toBe(599);
  });

  it("restantAcquittementS reste nul tant que le serveur dit que l'étape est faite", () => {
    expect(service.restantAcquittementS(incident(1, { restantAcquittementS: null, statut: 'ACQUITTE' }))).toBeNull();
    expect(service.restantResolutionS(incident(1, { restantResolutionS: null, statut: 'RESOLU' }))).toBeNull();
    expect(service.restantAcquittementS(incident(1))).not.toBeNull();
  });

  it('les actions passent par les bons points de l’API et mettent la liste à jour', () => {
    service.traiterMessage(message('INCIDENT', incident(1)));
    service.acquitter(1).subscribe();
    const req = http.expectOne('/api/incidents/1/acquittement');
    expect(req.request.method).toBe('POST');
    req.flush(incident(1, { statut: 'ACQUITTE' }));
    expect(service.nonAcquittes()).toBe(0);

    service.resoudre(1, 'Batterie remplacée sur site').subscribe();
    const res = http.expectOne('/api/incidents/1/resolution');
    expect(res.request.body).toEqual({ commentaire: 'Batterie remplacée sur site' });
    res.flush(incident(1, { statut: 'RESOLU' }));
    expect(service.actifs()).toHaveLength(0);

    service.modifierSla('CRITIQUE', 10, 120).subscribe();
    const sla = http.expectOne('/api/incidents/sla/CRITIQUE');
    expect(sla.request.method).toBe('PUT');
    expect(sla.request.body).toEqual({ acquittementMinutes: 10, resolutionMinutes: 120 });
    sla.flush([]);
  });

  it('le chargement initial ne demande que les incidents actifs', () => {
    service.recharger();
    const req = http.expectOne((r) => r.url === '/api/incidents');
    expect(req.request.params.get('actifs')).toBe('true');
    req.flush([incident(3), incident(2, { priorite: 'HAUTE' })]);
    expect(service.actifs().map((i) => i.id)).toEqual([3, 2]);
  });
});
