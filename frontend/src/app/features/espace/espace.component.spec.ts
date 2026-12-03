import { Component, input, output } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { authDeTest } from '../../core/auth/auth.testing';
import { Role } from '../../core/auth/permissions';
import { EspacesService } from '../../core/api/espaces.service';
import { espaceDeTest, espacesDeTest } from '../../core/api/espaces.testing';
import { InterventionsService } from '../../core/api/interventions.service';
import { intervention, interventionsDeTest } from '../../core/api/interventions.testing';
import { ChiffreCle, Espace } from '../../core/modeles';
import { CarteComponent, PointCarte } from '../../shared/carte.component';
import { PanneauAlertesComponent } from '../alertes/panneau-alertes.component';
import { EspaceComponent, appreciation } from './espace.component';
import { MesRapportsComponent } from './mes-rapports.component';

@Component({ selector: 'app-carte', standalone: true, template: '' })
class CarteFactice {
  readonly points = input.required<PointCarte[]>();
  readonly selection = input<string | null>(null);
  readonly selectionner = output<string>();
}

@Component({ selector: 'app-panneau-alertes', standalone: true, template: 'panneau des alertes' })
class PanneauFactice {
  readonly porteur = output<string>();
}

describe('EspaceComponent (espace filiale)', () => {
  let api: ReturnType<typeof espacesDeTest>;

  function creer(espace: Espace = espaceDeTest(), roles: Role[] = ['RESPONSABLE_FILIALE'], filiale: string | null = 'TPUB') {
    api = espacesDeTest(espace);
    TestBed.configureTestingModule({
      imports: [EspaceComponent],
      providers: [
        provideRouter([]),
        { provide: EspacesService, useValue: api },
        { provide: InterventionsService, useValue: interventionsDeTest([
          intervention(1, { statut: 'TERMINEE', titre: 'Écran remplacé' }),
          intervention(2, { porteurCode: 'TN-BIZ-003', titre: 'Écran éteint', technicienNom: null }),
        ]) },
        { provide: AuthService, useValue: authDeTest(roles, filiale) },
      ],
    });
    TestBed.overrideComponent(EspaceComponent, {
      remove: { imports: [CarteComponent, PanneauAlertesComponent] },
      add: { imports: [CarteFactice, PanneauFactice] },
    });
    const fixture = TestBed.createComponent(EspaceComponent);
    fixture.detectChanges();
    return fixture;
  }

  const texte = (e: HTMLElement, selecteur: string) =>
    Array.from(e.querySelectorAll(selecteur)).map((x) => x.textContent!.replace(/\s+/g, ' ').trim());

  it('affiche la synthèse, la recommandation et les chiffres clés de la filiale du responsable', () => {
    const fixture = creer();
    const e: HTMLElement = fixture.nativeElement;
    expect(api.demandes[0]).toEqual({ filtres: { periode: 'SEPT_JOURS' }, filiale: null });
    expect(e.querySelector('h1')?.textContent).toBe('Mes écrans');
    expect(texte(e, '.synthese p')[0]).toBe('25 écrans sur 26 fonctionnent.');
    expect(texte(e, '.synthese p')[1]).toContain('TN-BIZ-003 (Bizerte) est éteint depuis 10 min');
    expect(e.querySelector('.recommandation')?.textContent).toContain('Ce que nous vous conseillons');
    expect(texte(e, '.chiffre h3')).toEqual(['Écrans allumés', "Temps d'écran allumé", 'Personnes autour de vos écrans']);
    expect(texte(e, '.chiffre .valeur')[1]).toBe('97,6 % ▲');
    expect(e.querySelector('.chiffre .objectif.manque')?.textContent).toContain('au moins 98 %');
    expect(texte(e, '.chiffre .discret')).toContain('95 % la période précédente');
    expect(fixture.componentInstance.points().map((p) => p.couleur)).toEqual(['#f87171', '#34d399']);
  });

  it('montre les Porteurs, les alertes, les interventions ouvertes en premier, les graphiques et les détails repliés', () => {
    const e: HTMLElement = creer().nativeElement;
    expect(texte(e, '.porteurs thead th')).toEqual(['Porteur', 'Ville', 'Écran', 'Contenu affiché']);
    expect(texte(e, '.porteurs tbody tr')[1]).toContain('Promotion Ramadan');
    expect(e.querySelector('#alertes')?.textContent).toContain('panneau des alertes');
    expect(texte(e, 'td').some((t) => t === 'à assigner')).toBe(true);
    const objets = texte(e, 'section.grille table tbody tr');
    expect(objets.findIndex((t) => t.includes('Écran éteint'))).toBeLessThan(objets.findIndex((t) => t.includes('Écran remplacé')));
    expect(e.querySelectorAll('app-graphique-courbes').length).toBe(1);
    expect(e.querySelectorAll('app-graphique-barres').length).toBe(1);
    const detail = e.querySelector('details') as HTMLDetailsElement;
    expect(detail.open).toBe(false);
    expect(detail.querySelector('summary')?.textContent).toBe("Temps d'écran éteint par Porteur");
  });

  it("l'espace des données (TDC) n'a pas de panneau d'alertes", () => {
    const e: HTMLElement = creer(espaceDeTest({ filiale: 'TDC', espace: 'DONNEES', titre: 'Mes données' }), ['RESPONSABLE_FILIALE'], 'TDC').nativeElement;
    expect(e.querySelector('#alertes')).toBeNull();
  });

  it('change de période et télécharge le rapport', () => {
    const fixture = creer();
    const e: HTMLElement = fixture.nativeElement;
    Array.from(e.querySelectorAll<HTMLButtonElement>('.periodes button')).find((b) => b.textContent?.trim() === '30 jours')!.click();
    expect(api.demandes.at(-1)!.filtres.periode).toBe('TRENTE_JOURS');
    Array.from(e.querySelectorAll<HTMLButtonElement>('.rapport button')).find((b) => b.textContent?.trim() === 'PDF')!.click();
    fixture.detectChanges();
    expect(api.exports[0]).toEqual({ format: 'pdf', filtres: { periode: 'TRENTE_JOURS' }, filiale: null });
    expect(e.querySelector('.message')?.textContent).toContain('rapport.pdf');
  });

  it('la Direction choisit la filiale', () => {
    const fixture = creer(espaceDeTest(), ['DIRECTION'], null);
    expect(api.demandes[0].filiale).toBe('TPUB');
    fixture.componentInstance.changerFiliale('ANEO');
    expect(api.demandes.at(-1)!.filiale).toBe('ANEO');
    expect(fixture.nativeElement.querySelector('select')).not.toBeNull();
  });

  it("la flèche est verte si l'évolution va dans le bon sens", () => {
    const c = (tendance: ChiffreCle['tendance'], sens: ChiffreCle['sens']) => ({ ...espaceDeTest().chiffres[0], tendance, sens });
    expect(appreciation(c('HAUSSE', 'HAUSSE'))).toBe('bonne');
    expect(appreciation(c('HAUSSE', 'BAISSE'))).toBe('mauvaise');
    expect(appreciation(c('BAISSE', 'NEUTRE'))).toBe('neutre');
    expect(appreciation(c('STABLE', 'HAUSSE'))).toBe('neutre');
  });
});

describe('MesRapportsComponent', () => {
  it('rapport à la demande sur la période choisie et historique hebdomadaire', () => {
    const api = espacesDeTest(espaceDeTest(), [
      { id: 4, filiale: 'TPUB', debut: '2026-10-19', fin: '2026-10-25', genereLe: '2026-10-26T05:00:00Z' },
    ]);
    TestBed.configureTestingModule({
      imports: [MesRapportsComponent],
      providers: [
        provideRouter([]),
        { provide: EspacesService, useValue: api },
        { provide: AuthService, useValue: authDeTest(['RESPONSABLE_FILIALE'], 'TPUB') },
      ],
    });
    const fixture = TestBed.createComponent(MesRapportsComponent);
    fixture.detectChanges();
    const e: HTMLElement = fixture.nativeElement;
    expect(e.textContent).toContain('Mes écrans');
    expect(e.querySelector('select')).toBeNull();
    expect(e.querySelector('tbody tr')?.textContent).toContain('du 19/10/2026 au 25/10/2026');

    fixture.componentInstance.choisirPeriode('PERSONNALISEE');
    fixture.componentInstance.dates('2026-10-01', '2026-10-15');
    fixture.componentInstance.exporter('xlsx');
    expect(api.exports[0].filtres).toEqual({ periode: 'PERSONNALISEE', debut: '2026-10-01', fin: '2026-10-15' });
    expect(api.exports[0].filiale).toBeNull();

    Array.from(e.querySelectorAll<HTMLButtonElement>('tbody button')).find((b) => b.textContent?.trim() === 'PDF')!.click();
    expect(api.telechargements).toEqual([{ id: 4, format: 'pdf' }]);
  });
});
