import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { InterventionsService } from '../../core/api/interventions.service';
import { intervention, interventionsDeTest } from '../../core/api/interventions.testing';
import { ParcService } from '../../core/api/parc.service';
import { FicheParc, Technicien } from '../../core/modeles';
import { PlanificateurTourneesComponent } from './planificateur-tournees.component';
import { jourTunis } from './planificateur-tournees';

describe('PlanificateurTourneesComponent', () => {
  const jour = '2026-11-03';
  const parc: FicheParc[] = [
    { code: 'TN-SOU-001', type: 'A', ville: 'Sousse', latitude: 35.8256, longitude: 10.636, statut: 'EN_SERVICE',
      dateMiseEnServicePrevue: '2026-01-01', miseEnServiceAt: null, motifMaintenance: null, retireAt: null,
      motifRetrait: null, creeAt: '2026-01-01T00:00:00Z', modifieAt: '2026-01-01T00:00:00Z', supprimable: false },
  ];
  const techniciens: Technicien[] = [
    { id: 'a', identifiant: 'tarek', nom: 'Tarek Technicien' },
    { id: 'b', identifiant: 'amel', nom: 'Amel Ben Ali' },
  ];

  function creer(liste = [
    intervention(1, { datePrevue: jour, technicien: null, technicienNom: null }),
    intervention(2, { datePrevue: jour, technicien: 'parti', technicienNom: 'Parti Ailleurs' }),
    intervention(3, { datePrevue: jour, technicien: 'tarek', technicienNom: 'Tarek Technicien' }),
  ]) {
    const api = interventionsDeTest(liste, [], techniciens);
    TestBed.configureTestingModule({
      imports: [PlanificateurTourneesComponent],
      providers: [
        { provide: InterventionsService, useValue: api },
        { provide: ParcService, useValue: { lister: () => of(parc) } },
      ],
    });
    const fixture = TestBed.createComponent(PlanificateurTourneesComponent);
    fixture.componentInstance.jour.set(jour);
    fixture.componentInstance.charger();
    fixture.detectChanges();
    return { fixture, api, e: fixture.nativeElement as HTMLElement };
  }

  it('se présente comme une aide à la décision : suggestion, pas un ordre', () => {
    const { e } = creer();
    expect(e.querySelector('h2')?.textContent).toContain('Aide à la décision');
    expect(e.textContent).toContain('suggestion, pas un ordre');
    expect(e.textContent).toContain('Rien n\'est modifié tant que vous ne confirmez pas');
    expect(e.textContent).toContain('Africa/Tunis');
    expect(e.textContent).toContain('à vol d\'oiseau');
  });

  it('affiche et compte les interventions écartées au lieu de les ignorer', () => {
    const { e } = creer();
    const bloc = e.querySelector('.ecartees') as HTMLElement;
    expect(bloc).not.toBeNull();
    expect(bloc.textContent).toContain('1 intervention(s) écartée(s)');
    expect(bloc.textContent).toContain('#2');
    expect(bloc.textContent).toContain('Parti Ailleurs');
    expect(bloc.textContent).toContain('absent de l\'annuaire des techniciens');
  });

  it('n’affiche pas le bloc des écartées quand tout est assigné à un technicien disponible', () => {
    const { e } = creer([intervention(3, { datePrevue: jour, technicien: 'tarek' })]);
    expect(e.querySelector('.ecartees')).toBeNull();
  });

  it('lit le jour demandé sans la fenêtre des récentes, et les interventions en cours de tous les jours', () => {
    const { api } = creer();
    expect(api.filtres.some((f) => f.datePrevue === jour)).toBe(true);
    expect(api.filtres.some((f) => f.statut === 'EN_COURS')).toBe(true);
  });

  it('indique la charge réelle du jour déjà assignée au technicien', () => {
    const { e } = creer([
      intervention(3, { datePrevue: jour, technicien: 'tarek', technicienNom: 'Tarek Technicien' }),
      intervention(4, { datePrevue: '2026-10-01', statut: 'EN_COURS', technicien: 'tarek', technicienNom: 'Tarek Technicien' }),
    ]);
    expect(e.querySelector('.tournee .discret')?.textContent).toContain('Charge du jour déjà assignée : 2');
  });

  it('propose par défaut le jour de Tunis', () => {
    TestBed.configureTestingModule({
      imports: [PlanificateurTourneesComponent],
      providers: [
        { provide: InterventionsService, useValue: interventionsDeTest([], [], techniciens) },
        { provide: ParcService, useValue: { lister: () => of(parc) } },
      ],
    });
    const fixture = TestBed.createComponent(PlanificateurTourneesComponent);
    expect(fixture.componentInstance.jour()).toBe(jourTunis());
  });

  it('recharge les données quand on change de jour et ignore une date invalide', () => {
    const { fixture, api } = creer();
    const avant = api.filtres.length;
    fixture.componentInstance.changerJour('pas-une-date');
    expect(api.filtres.length).toBe(avant);
    fixture.componentInstance.changerJour('2026-11-04');
    expect(api.filtres.slice(avant).some((f) => f.datePrevue === '2026-11-04')).toBe(true);
    expect(fixture.componentInstance.jour()).toBe('2026-11-04');
  });
});
