import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { DemandeRegle, RegleAlerte } from '../../core/modeles';
import { AuthService } from '../../core/auth/auth.service';
import { authDeTest } from '../../core/auth/auth.testing';
import { Role } from '../../core/auth/permissions';
import { AlertesService } from '../../core/api/alertes.service';
import { ReglesComponent } from './regles.component';

/** Mêmes règles que les règles par défaut du service Alertes. */
const REGLES: RegleAlerte[] = [
  { id: 1, nom: 'Batterie faible', metrique: 'BATTERIE_PCT', operateur: 'INFERIEUR', seuil: 20, severite: 'MAJEURE', active: true, condition: '< 20 %' },
  { id: 2, nom: 'Batterie critique', metrique: 'BATTERIE_PCT', operateur: 'INFERIEUR', seuil: 10, severite: 'CRITIQUE', active: true, condition: '< 10 %' },
  { id: 3, nom: 'Écran éteint', metrique: 'ECRAN_ACTIF', operateur: 'EGAL', seuil: 0, severite: 'MAJEURE', active: true, condition: '' },
  { id: 4, nom: 'Débit faible', metrique: 'DEBIT_MBPS', operateur: 'INFERIEUR', seuil: 5, severite: 'MINEURE', active: true, condition: '< 5 Mbps' },
  { id: 5, nom: 'Porteur hors ligne', metrique: 'HORS_LIGNE', operateur: 'EGAL', seuil: 1, severite: 'CRITIQUE', active: true, condition: '' },
];

describe('ReglesComponent', () => {
  let envois: { id: number; demande: DemandeRegle }[];

  function creer(roles: Role[] = ['ADMIN']) {
    envois = [];
    const api: Partial<AlertesService> = {
      regles: () => of(REGLES),
      modifierRegle: (id: number, demande: DemandeRegle) => {
        envois.push({ id, demande });
        const regle = REGLES.find((r) => r.id === id)!;
        return of({ ...regle, ...demande });
      },
      recharger: () => undefined,
    };
    TestBed.configureTestingModule({
      imports: [ReglesComponent],
      providers: [{ provide: AlertesService, useValue: api }, { provide: AuthService, useValue: authDeTest(roles) }],
    });
    const fixture = TestBed.createComponent(ReglesComponent);
    fixture.detectChanges();
    return fixture;
  }

  function selects(element: HTMLElement): HTMLSelectElement[] {
    return Array.from(element.querySelectorAll<HTMLSelectElement>('select'));
  }

  it('affiche la vraie sévérité de chaque règle dans la liste déroulante', () => {
    const fixture = creer();
    const affichees = selects(fixture.nativeElement).map((s) => s.value);
    expect(affichees).toEqual(['MAJEURE', 'CRITIQUE', 'MAJEURE', 'MINEURE', 'CRITIQUE']);
    const libelles = selects(fixture.nativeElement).map((s) => s.selectedOptions[0]?.textContent?.trim());
    expect(libelles).toEqual(['Majeure', 'Critique', 'Majeure', 'Mineure', 'Critique']);
  });

  it("Enregistrer après un changement de seuil garde la sévérité de la règle", () => {
    const fixture = creer();
    const element: HTMLElement = fixture.nativeElement;
    const seuil = element.querySelector<HTMLInputElement>('input[type="number"]')!;
    seuil.value = '25';
    seuil.dispatchEvent(new Event('input'));
    fixture.detectChanges();

    const boutons = Array.from(element.querySelectorAll<HTMLButtonElement>('button'));
    boutons[0].click();
    fixture.detectChanges();

    expect(envois).toHaveLength(1);
    expect(envois[0].id).toBe(1);
    expect(envois[0].demande).toEqual({
      nom: 'Batterie faible', metrique: 'BATTERIE_PCT', operateur: 'INFERIEUR', seuil: 25, severite: 'MAJEURE', active: true,
    });
    // après l'enregistrement, la liste affiche toujours la bonne sévérité
    expect(selects(element)[0].value).toBe('MAJEURE');
  });

  it('changer la sévérité envoie la nouvelle valeur et la conserve à l\'affichage', () => {
    const fixture = creer();
    const element: HTMLElement = fixture.nativeElement;
    const select = selects(element)[3];
    select.value = 'MAJEURE';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();

    Array.from(element.querySelectorAll<HTMLButtonElement>('button'))[3].click();
    fixture.detectChanges();

    expect(envois[0].demande.severite).toBe('MAJEURE');
    expect(selects(element).map((s) => s.value)).toEqual(['MAJEURE', 'CRITIQUE', 'MAJEURE', 'MAJEURE', 'CRITIQUE']);
  });

  it("en lecture seule (opérateur, responsable), aucun champ n'est modifiable et il n'y a pas de bouton Enregistrer", () => {
    for (const roles of [['OPERATEUR'], ['RESPONSABLE_FILIALE']] as Role[][]) {
      TestBed.resetTestingModule();
      const fixture = creer(roles);
      const element: HTMLElement = fixture.nativeElement;
      expect(selects(element).map((s) => s.value)).toEqual(['MAJEURE', 'CRITIQUE', 'MAJEURE', 'MINEURE', 'CRITIQUE']);
      expect(element.querySelectorAll('button')).toHaveLength(0);
      expect(selects(element).every((s) => s.disabled)).toBe(true);
      expect(Array.from(element.querySelectorAll<HTMLInputElement>('input')).every((i) => i.disabled)).toBe(true);
      expect(element.textContent).toContain('Lecture seule');
    }
  });

  it("le bouton Enregistrer reste désactivé tant que rien n'a changé", () => {
    const fixture = creer();
    const boutons = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll<HTMLButtonElement>('button'));
    expect(boutons.every((b) => b.disabled)).toBe(true);
  });
});
