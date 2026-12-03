import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { provideRouter } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { authDeTest } from '../../core/auth/auth.testing';
import { Role } from '../../core/auth/permissions';
import { IncidentsService } from '../../core/api/incidents.service';
import { incident, incidentsDeTest } from '../../core/api/incidents.testing';
import { Incident } from '../../core/modeles';
import { IncidentsComponent } from './incidents.component';

describe('IncidentsComponent', () => {
  let api: ReturnType<typeof incidentsDeTest>;

  function creer(roles: Role[] = ['OPERATEUR'], extra: Incident[] = []) {
    api = incidentsDeTest([
      incident(1, { priorite: 'CRITIQUE', statut: 'OUVERT', restantAcquittementS: 600 }),
      incident(2, { priorite: 'HAUTE', statut: 'ACQUITTE', porteurCode: 'TN-SFX-001', acquitteLe: '2026-11-04T10:02:00Z',
        restantAcquittementS: null, echeanceResolution: '2026-11-04T10:00:00Z', escaladeMax: 'ESCALADE_1', escaladeCycle: 'ESCALADE_1' }),
      ...extra,
    ]);
    TestBed.configureTestingModule({
      imports: [IncidentsComponent],
      providers: [
        provideRouter([]),
        { provide: IncidentsService, useValue: api },
        { provide: AuthService, useValue: authDeTest(roles) },
      ],
    });
    const fixture = TestBed.createComponent(IncidentsComponent);
    fixture.detectChanges();
    return fixture;
  }

  const lignes = (e: HTMLElement) => Array.from(e.querySelectorAll('tbody tr'));

  it('liste les incidents actifs avec priorité, statut et compteurs SLA', () => {
    const e: HTMLElement = creer().nativeElement;
    expect(e.querySelector('h1')?.textContent).toBe('Incidents');
    expect(lignes(e)).toHaveLength(2);
    const premiere = lignes(e)[0].textContent ?? '';
    expect(premiere).toContain('INC-0001');
    expect(premiere).toContain('TN-SOU-001');
    expect(premiere).toContain('Critique');
    expect(premiere).toContain('Ouvert');
    expect(premiere).toContain('Reste 10 min 00 s'); // échéance 10 h 15, il est 10 h 05
    const seconde = lignes(e)[1].textContent ?? '';
    expect(seconde).toContain('Acquitté à');
    expect(seconde).toContain('Dépassé de 5 min 00 s'); // résolution attendue à 10 h 00
    expect(seconde).toContain('Escalade niveau 1');
    expect(api.filtres[0]).toEqual({ statut: null, priorite: null, porteur: null, actifs: true });
  });

  it('colore le compteur selon son urgence', () => {
    const e: HTMLElement = creer().nativeElement;
    expect(e.querySelector('.compteur.bientot')?.textContent).toContain('Reste 10 min 00 s');
    expect(e.querySelector('.compteur.depasse')?.textContent).toContain('Dépassé de 5 min 00 s');
  });

  it('affiche la synthèse', () => {
    const e: HTMLElement = creer().nativeElement;
    expect(e.querySelector('.synthese')?.textContent).toContain('Incidents actifs');
    expect(e.querySelector('.synthese')?.textContent).toContain('À acquitter');
  });

  it('le filtre de priorité relance la recherche', () => {
    const fixture = creer();
    const e: HTMLElement = fixture.nativeElement;
    const select = e.querySelector<HTMLSelectElement>('select[aria-label="Filtrer par priorité"]')!;
    select.value = 'HAUTE';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(api.filtres.at(-1)).toMatchObject({ priorite: 'HAUTE' });
    expect(lignes(e)).toHaveLength(1);
  });

  it("seul l'administrateur règle les délais SLA", () => {
    const admin: HTMLElement = creer(['ADMIN']).nativeElement;
    expect(Array.from(admin.querySelectorAll('button')).some((b) => b.textContent?.trim() === 'Délais SLA')).toBe(true);
    TestBed.resetTestingModule();
    const operateur: HTMLElement = creer(['OPERATEUR']).nativeElement;
    expect(Array.from(operateur.querySelectorAll('button')).some((b) => b.textContent?.trim() === 'Délais SLA')).toBe(false);
  });

  it("l'administrateur enregistre les délais d'une priorité", () => {
    const fixture = creer(['ADMIN']);
    const e: HTMLElement = fixture.nativeElement;
    Array.from(e.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Délais SLA')!.click();
    fixture.detectChanges();
    const lignesSla = e.querySelectorAll('.edition-sla');
    expect(lignesSla).toHaveLength(4);
    const entrees = lignesSla[0].querySelectorAll('input');
    entrees[0].value = '10';
    entrees[0].dispatchEvent(new Event('input'));
    entrees[1].value = '120';
    entrees[1].dispatchEvent(new Event('input'));
    lignesSla[0].querySelector('button')!.click();
    fixture.detectChanges();
    expect(api.appels).toContain('sla CRITIQUE 10 120');
    expect(e.querySelector('.bandeau.succes')?.textContent).toContain('Critique');
  });

  it('refuse des délais incohérents', () => {
    const fixture = creer(['ADMIN']);
    const e: HTMLElement = fixture.nativeElement;
    Array.from(e.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Délais SLA')!.click();
    fixture.detectChanges();
    const ligne = e.querySelectorAll('.edition-sla')[1];
    const entrees = ligne.querySelectorAll('input');
    entrees[1].value = '10';
    entrees[1].dispatchEvent(new Event('input'));
    ligne.querySelector('button')!.click();
    fixture.detectChanges();
    expect(api.appels.some((a) => a.startsWith('sla HAUTE'))).toBe(false);
    expect(e.querySelector('.bandeau.erreur')?.textContent).toContain('inférieur au délai de résolution');
  });

  it('un technicien voit « Mes incidents » sans réglage SLA', () => {
    const e: HTMLElement = creer(['TECHNICIEN']).nativeElement;
    expect(e.querySelector('h1')?.textContent).toBe('Mes incidents');
    expect(Array.from(e.querySelectorAll('button')).some((b) => b.textContent?.trim() === 'Délais SLA')).toBe(false);
  });

  it('propose aux opérateurs la résolution groupée, avec le nombre d’incidents et un commentaire obligatoire', () => {
    const fixture = creer(['OPERATEUR']);
    const e: HTMLElement = fixture.nativeElement;
    api.resolvables = () => of({ nombre: 3 });
    const bouton = (texte: string) => Array.from(e.querySelectorAll('button')).find((b) => b.textContent?.includes(texte)) as HTMLButtonElement;
    bouton('Résoudre les incidents dont toutes les alertes sont résolues').click();
    fixture.detectChanges();
    const confirmer = bouton('Confirmer : résoudre 3 incident(s)');
    expect(confirmer.disabled).toBe(true);
    const zone = e.querySelector<HTMLTextAreaElement>('section[aria-label="Résolution groupée"] textarea')!;
    zone.value = 'recette : données de test';
    zone.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(confirmer.disabled).toBe(false);
  });

  it('ne propose pas la résolution groupée à la Direction', () => {
    const e: HTMLElement = creer(['DIRECTION']).nativeElement;
    expect(e.textContent).not.toContain('Résoudre les incidents dont toutes les alertes sont résolues');
  });

  it('affiche l’escalade du cycle en cours : un incident rouvert repart sans escalade', () => {
    const rouvert = incident(3, { priorite: 'CRITIQUE', statut: 'OUVERT', porteurCode: 'TN-GAB-001', reouvertures: 1, escaladeMax: 'ESCALADE_2', escaladeCycle: null });
    const e: HTMLElement = creer(['OPERATEUR'], [rouvert]).nativeElement;
    const ligne = (code: string) => lignes(e).find((l) => l.textContent?.includes(code))!;
    expect(ligne('TN-SFX-001').textContent).toContain('Escalade niveau 1');
    expect(ligne('TN-GAB-001').textContent).not.toContain('Escalade niveau');
  });
});
