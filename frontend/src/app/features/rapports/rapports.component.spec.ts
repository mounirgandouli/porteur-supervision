import { TestBed } from '@angular/core/testing';
import { AuthService } from '../../core/auth/auth.service';
import { authDeTest } from '../../core/auth/auth.testing';
import { RapportsService } from '../../core/api/rapports.service';
import { indicateursDeTest, rapportsDeTest } from '../../core/api/rapports.testing';
import { Indicateurs } from '../../core/modeles';
import { RapportsComponent } from './rapports.component';

describe('RapportsComponent (tableau de bord)', () => {
  let api: ReturnType<typeof rapportsDeTest>;

  function creer(indicateurs: Indicateurs = indicateursDeTest()) {
    api = rapportsDeTest(indicateurs);
    TestBed.configureTestingModule({
      imports: [RapportsComponent],
      providers: [
        { provide: RapportsService, useValue: api },
        { provide: AuthService, useValue: authDeTest(['DIRECTION']) },
      ],
    });
    const fixture = TestBed.createComponent(RapportsComponent);
    fixture.detectChanges();
    return fixture;
  }

  const titres = (e: HTMLElement) => Array.from(e.querySelectorAll('section.section h2')).map((h) => h.textContent?.trim());
  const bouton = (e: HTMLElement, texte: string) =>
    Array.from(e.querySelectorAll<HTMLButtonElement>('button')).find((b) => b.textContent?.trim() === texte)!;

  it('affiche toutes les sections, tuiles et graphiques pour la Direction', () => {
    const e: HTMLElement = creer().nativeElement;
    expect(api.demandes[0].periode).toBe('SEPT_JOURS');
    expect(titres(e)).toEqual(['Disponibilité', 'Énergie', 'Alertes', 'Commandes à distance', 'Interventions', 'Audience Wi-Fi']);
    expect(e.textContent).toContain('87.5 %');
    expect(e.textContent).toContain('Tarek Technicien');
    expect(e.querySelectorAll('app-graphique-courbes').length).toBe(3);
    expect(e.querySelectorAll('app-graphique-barres').length).toBe(5);
    expect(e.querySelectorAll('svg path').length).toBeGreaterThan(0);
    expect(e.querySelector('.bandeau.perimetre')).toBeNull();
  });

  it("un responsable ne voit que les sections reçues, avec un bandeau de périmètre", () => {
    const e: HTMLElement = creer(indicateursDeTest({
      filiale: 'TPUB', sections: ['DISPONIBILITE_ECRANS', 'ALERTES', 'INTERVENTIONS', 'AUDIENCE'],
      energie: null, commandes: null,
      disponibilite: { ...indicateursDeTest().disponibilite!, tauxEnService: null, tauxDegrade: null, tauxReseau: null },
    })).nativeElement;
    expect(titres(e)).toEqual(['Disponibilité', 'Alertes', 'Interventions', 'Audience Wi-Fi']);
    expect(e.querySelector('.bandeau.perimetre')?.textContent).toContain('TPUB');
    expect(e.textContent).toContain('disponibilité des écrans');
    expect(e.textContent).not.toContain('du temps EN_SERVICE');
    expect(e.textContent).not.toContain('disponibilité réseau');
  });

  it('les filtres relancent le calcul ; la période personnalisée attend « Appliquer »', () => {
    const fixture = creer();
    const e: HTMLElement = fixture.nativeElement;
    bouton(e, "Aujourd'hui").click();
    expect(api.demandes.at(-1)!.periode).toBe('AUJOURDHUI');

    const [ville, type] = Array.from(e.querySelectorAll<HTMLSelectElement>('.filtres select'));
    ville.value = 'Tunis';
    ville.dispatchEvent(new Event('change'));
    type.value = 'D';
    type.dispatchEvent(new Event('change'));
    expect(api.demandes.at(-1)).toMatchObject({ periode: 'AUJOURDHUI', ville: 'Tunis', type: 'D' });

    const avant = api.demandes.length;
    bouton(e, 'Personnalisée').click();
    fixture.detectChanges();
    expect(api.demandes.length).toBe(avant);
    const [debut, fin] = Array.from(e.querySelectorAll<HTMLInputElement>('input[type="date"]'));
    debut.value = '2026-10-01';
    debut.dispatchEvent(new Event('change'));
    fin.value = '2026-10-15';
    fin.dispatchEvent(new Event('change'));
    bouton(e, 'Appliquer').click();
    expect(api.demandes.at(-1)).toMatchObject({ periode: 'PERSONNALISEE', debut: '2026-10-01', fin: '2026-10-15', ville: 'Tunis' });
  });

  it('exporte en PDF et en Excel avec les filtres courants', () => {
    const fixture = creer();
    const e: HTMLElement = fixture.nativeElement;
    bouton(e, 'Exporter PDF').click();
    fixture.detectChanges();
    bouton(e, 'Exporter Excel').click();
    fixture.detectChanges();
    expect(api.exports.map((x) => x.format)).toEqual(['pdf', 'xlsx']);
    expect(api.exports[0].filtres.periode).toBe('SEPT_JOURS');
    expect(e.querySelector('.bandeau.succes')?.textContent).toContain('Rapport Excel enregistré : rapport.xlsx');
  });

  it('message quand le périmètre est vide', () => {
    const e: HTMLElement = creer(indicateursDeTest({
      filiale: 'TPOT', sections: [], disponibilite: null, energie: null, alertes: null, commandes: null, interventions: null, audience: null,
    })).nativeElement;
    expect(e.textContent).toContain('Aucun indicateur dans votre périmètre.');
  });
});
