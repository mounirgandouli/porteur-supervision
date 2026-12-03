import { TestBed } from '@angular/core/testing';
import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { CampagnesService, conflitsDe, messageErreurCampagne } from './campagnes.service';

describe('CampagnesService', () => {
  let service: CampagnesService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(CampagnesService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('filtre la liste par statut et par ville', () => {
    service.campagnes({ statut: 'PLANIFIEE', ville: 'Sousse' }).subscribe();
    const req = http.expectOne((r) => r.url === '/api/campagnes');
    expect(req.request.params.get('statut')).toBe('PLANIFIEE');
    expect(req.request.params.get('ville')).toBe('Sousse');
    expect(req.request.params.has('annonceur')).toBe(false);
    req.flush([]);
  });

  it('valide une campagne par POST', () => {
    service.valider(4).subscribe();
    const req = http.expectOne('/api/campagnes/4/validation');
    expect(req.request.method).toBe('POST');
    req.flush({});
  });

  it("prolonge une campagne en n'envoyant que la nouvelle date de fin", () => {
    service.prolonger(4, '2026-12-31').subscribe();
    const req = http.expectOne('/api/campagnes/4/fin');
    expect(req.request.method).toBe('PATCH');
    expect(req.request.body).toEqual({ dateFin: '2026-12-31' });
    req.flush({});
  });
});

describe('erreurs des campagnes', () => {
  it('affiche le détail renvoyé par le service', () => {
    const e = new HttpErrorResponse({ status: 409, error: { detail: 'Conflit de créneau.' } });
    expect(messageErreurCampagne(e)).toBe('Conflit de créneau.');
  });

  it("traduit un 403 sans détail et l'absence de réponse", () => {
    expect(messageErreurCampagne(new HttpErrorResponse({ status: 403 }))).toContain("pas le droit");
    expect(messageErreurCampagne(new HttpErrorResponse({ status: 0 }))).toContain('Aucune réponse du serveur');
  });

  it('montre le vrai motif des erreurs 400, 403, 409 et 500 au lieu de « injoignable »', () => {
    for (const [status, detail] of [[400, 'La date de fin précède la date de début.'], [403, 'Rôle insuffisant.'],
      [409, 'Un écran est déjà pris.'], [500, 'Erreur interne : base indisponible.']] as const) {
      const message = messageErreurCampagne(new HttpErrorResponse({ status, error: { detail } }));
      expect(message).toBe(detail);
      expect(message).not.toContain('njoignable');
    }
    expect(messageErreurCampagne(new HttpErrorResponse({ status: 500 }))).toBe('Erreur du service Campagnes (500).');
    expect(messageErreurCampagne(new HttpErrorResponse({ status: 502 }))).toContain('indisponible (erreur 502)');
    expect(messageErreurCampagne(new HttpErrorResponse({ status: 400 }))).toBe('Requête refusée (400).');
    expect(messageErreurCampagne(new HttpErrorResponse({ status: 401 }))).toContain('session a expiré');
  });

  it('ne lit les conflits que dans une erreur 409', () => {
    const conflits = [{ campagneId: 2 }];
    expect(conflitsDe(new HttpErrorResponse({ status: 409, error: { conflits } }))).toEqual(conflits as never);
    expect(conflitsDe(new HttpErrorResponse({ status: 400, error: { conflits } }))).toEqual([]);
  });
});
