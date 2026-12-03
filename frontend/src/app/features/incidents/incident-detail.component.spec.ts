import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { authDeTest } from '../../core/auth/auth.testing';
import { Role } from '../../core/auth/permissions';
import { IaService } from '../../core/api/ia.service';
import { iaDeTest } from '../../core/api/ia.testing';
import { IncidentsService } from '../../core/api/incidents.service';
import { incident, incidentsDeTest } from '../../core/api/incidents.testing';
import { Incident } from '../../core/modeles';
import { IncidentDetailComponent } from './incident-detail.component';

describe('IncidentDetailComponent', () => {
  let api: ReturnType<typeof incidentsDeTest>;

  function creer(i: Incident, roles: Role[] = ['OPERATEUR']) {
    api = incidentsDeTest([i]);
    TestBed.configureTestingModule({
      imports: [IncidentDetailComponent],
      providers: [
        provideRouter([]),
        { provide: IncidentsService, useValue: api },
        { provide: IaService, useValue: iaDeTest() },
        { provide: AuthService, useValue: authDeTest(roles) },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id: String(i.id) }) } } },
      ],
    });
    const fixture = TestBed.createComponent(IncidentDetailComponent);
    fixture.detectChanges();
    return fixture;
  }

  const bouton = (e: HTMLElement, texte: string) =>
    Array.from(e.querySelectorAll<HTMLElement>('button, a.bouton')).find((b) => b.textContent?.trim() === texte);

  it("affiche l'en-tête, les compteurs, les alertes et la chronologie", () => {
    const e: HTMLElement = creer(incident(42)).nativeElement;
    expect(e.querySelector('h1')?.textContent).toContain('INC-0042 · TN-SOU-001');
    expect(e.textContent).toContain('Critique');
    expect(e.textContent).toContain('Reste 10 min 00 s');
    expect(e.textContent).toContain('Batterie à 8 %');
    expect(e.textContent).toContain('Incident ouvert sur TN-SOU-001.');
    expect(e.textContent).toContain('Aucune intervention n’est liée');
  });

  it('un opérateur acquitte, crée une intervention ou résout selon le statut', () => {
    const ouvert: HTMLElement = creer(incident(1)).nativeElement;
    expect(bouton(ouvert, 'Acquitter')).toBeDefined();
    expect(bouton(ouvert, 'Créer une intervention')).toBeDefined();
    expect(bouton(ouvert, 'Résoudre')).toBeUndefined(); // il faut d'abord acquitter

    TestBed.resetTestingModule();
    const acquitte: HTMLElement = creer(incident(2, { statut: 'ACQUITTE', restantAcquittementS: null })).nativeElement;
    expect(bouton(acquitte, 'Acquitter')).toBeUndefined();
    expect(bouton(acquitte, 'Résoudre')).toBeDefined();
  });

  it("le lien « Créer une intervention » pré-remplit le formulaire avec l'incident", () => {
    const e: HTMLElement = creer(incident(42)).nativeElement;
    const lien = bouton(e, 'Créer une intervention') as HTMLAnchorElement;
    const url = decodeURIComponent(lien.getAttribute('href') ?? '');
    expect(url).toContain('/interventions?');
    expect(url).toContain('porteur=TN-SOU-001');
    expect(url).toContain('incident=42');
    expect(url).toContain('alerte=41');
    expect(url).toContain('priorite=URGENTE');
  });

  it("acquitter appelle le service et affiche l'incident acquitté", () => {
    const fixture = creer(incident(1));
    const e: HTMLElement = fixture.nativeElement;
    bouton(e, 'Acquitter')!.click();
    fixture.detectChanges();
    expect(api.appels).toContain('acquitter 1');
    expect(e.textContent).toContain('Incident acquitté.');
    expect(e.textContent).toContain('Acquitté');
  });

  it('la résolution exige un commentaire de 10 caractères', () => {
    const fixture = creer(incident(3, { statut: 'EN_INTERVENTION', restantAcquittementS: null }));
    const e: HTMLElement = fixture.nativeElement;
    bouton(e, 'Résoudre')!.click();
    fixture.detectChanges();
    const confirmer = bouton(e, 'Confirmer la résolution') as HTMLButtonElement;
    expect(confirmer.disabled).toBe(true);
    const zone = e.querySelector<HTMLTextAreaElement>('section[aria-label="Résolution de l’incident"] textarea')!;
    zone.value = 'Batterie remplacée sur site';
    zone.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(confirmer.disabled).toBe(false);
    confirmer.click();
    fixture.detectChanges();
    expect(api.appels).toContain('resoudre 3 Batterie remplacée sur site');
    expect(e.textContent).toContain('Incident résolu.');
  });

  it('signale la résolution proposée quand les alertes sont résolues', () => {
    const e: HTMLElement = creer(incident(4, { statut: 'EN_INTERVENTION', resolutionProposee: true, restantAcquittementS: null })).nativeElement;
    expect(e.querySelector('.bandeau.proposition')?.textContent).toContain('Résolution proposée : toutes les alertes sont résolues');
  });

  it('distingue les alertes préventives de l’IA et celles qu’une alerte réelle a remplacées', () => {
    const i = incident(5);
    i.alertes.push({ ...i.alertes[0], alerteId: 50, type: 'PREDICTION', severite: 'MINEURE', message: 'Autonomie prévue : 2 h',
      remplaceeParAlerteId: 41 });
    const e: HTMLElement = creer(i).nativeElement;
    expect(e.textContent).toContain('alerte préventive (IA)');
    expect(e.textContent).toContain('remplacée par l’alerte réelle #41');
  });

  it("n'offre aucune action à la Direction, aux responsables ni au technicien", () => {
    for (const role of ['DIRECTION', 'RESPONSABLE_FILIALE', 'TECHNICIEN'] as Role[]) {
      TestBed.resetTestingModule();
      const e: HTMLElement = creer(incident(6), [role]).nativeElement;
      expect(bouton(e, 'Acquitter')).toBeUndefined();
      expect(bouton(e, 'Créer une intervention')).toBeUndefined();
      expect(bouton(e, 'Ajouter la note')).toBeUndefined();
      expect(e.querySelector('h1')?.textContent).toContain('INC-0006');
    }
  });

  it('ajoute une note à la chronologie', () => {
    const fixture = creer(incident(7));
    const e: HTMLElement = fixture.nativeElement;
    const zone = e.querySelector<HTMLTextAreaElement>('section[aria-label="Chronologie"] textarea')!;
    zone.value = 'Technicien prévenu';
    zone.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    (bouton(e, 'Ajouter la note') as HTMLButtonElement).click();
    expect(api.appels).toContain('commenter 7 Technicien prévenu');
  });
});
