import { TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { authDeTest } from '../../core/auth/auth.testing';
import { Role } from '../../core/auth/permissions';
import { IaService } from '../../core/api/ia.service';
import { iaDeTest } from '../../core/api/ia.testing';
import { StockService } from '../../core/api/stock.service';
import { piece, stockDeTest } from '../../core/api/stock.testing';
import { MouvementStock, PredictionPorteur } from '../../core/modeles';
import { StockComponent, besoinBatteries } from './stock.component';

const prediction = (code: string, autonomieH: number, risque: number, extra: Partial<PredictionPorteur> = {}) =>
  ({ porteurCode: code, autonomieH, risque, metriqueAlerte: 'BATTERIE_PCT', fraicheur: 'ACTUELLE', ...extra }) as PredictionPorteur;

describe('besoinBatteries', () => {
  it("compte les Porteurs en alerte préventive batterie et ce qui manque en stock", () => {
    const predictions = [prediction('A', 2.5, 10), prediction('B', 10, 80), prediction('C', 10, 20),
      prediction('D', 1, 90, { fraicheur: 'PERIMEE' }), prediction('E', 1, 90, { metriqueAlerte: 'ECRAN_ACTIF' })];
    expect(besoinBatteries(predictions, 1)).toEqual({ porteurs: 2, acommander: 1 });
    expect(besoinBatteries(predictions, 5)).toEqual({ porteurs: 2, acommander: 0 });
    expect(besoinBatteries([], 0)).toEqual({ porteurs: 0, acommander: 0 });
  });
});

describe('StockComponent', () => {
  const mouvement: MouvementStock = { id: 1, date: '2026-11-22T17:30:00Z', pieceReference: 'BATTERIE', quantite: -1,
    type: 'SORTIE_INTERVENTION', interventionId: 51, auteur: 'technicien' };

  function creer(roles: Role[], pieces = [piece('BATTERIE', 'Batterie', 2, 2), piece('ECRAN', 'Écran', 4, 2)],
                 predictions: PredictionPorteur[] | 'erreur' = []) {
    const stock = stockDeTest(pieces, [mouvement]);
    TestBed.configureTestingModule({
      imports: [StockComponent],
      providers: [
        { provide: StockService, useValue: stock },
        { provide: IaService, useValue: predictions === 'erreur' ? { ...iaDeTest(), risques: () => throwError(() => new HttpErrorResponse({ status: 403 })) } : { ...iaDeTest(), risques: () => of(predictions) } },
        { provide: AuthService, useValue: authDeTest(roles) },
      ],
    });
    const fixture = TestBed.createComponent(StockComponent);
    fixture.detectChanges();
    return { fixture, stock, e: fixture.nativeElement as HTMLElement };
  }

  it('affiche le badge « Stock bas » rouge au seuil ou en dessous, pas au-dessus', () => {
    const { e } = creer(['OPERATEUR']);
    const lignes = Array.from(e.querySelectorAll('tbody tr')).filter((tr) => tr.textContent?.includes('Batterie') || tr.textContent?.includes('Écran'));
    expect(lignes[0].querySelector('[data-stock-bas]')?.textContent?.trim()).toBe('Stock bas');
    expect(lignes[1].querySelector('[data-stock-bas]')).toBeNull();
    expect(lignes[1].textContent).toContain('Suffisant');
  });

  it("réapprovisionne : ADMIN et OPERATEUR voient le bouton, la quantité s'ajoute", () => {
    const { fixture, stock, e } = creer(['ADMIN']);
    const bouton = Array.from(e.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Réapprovisionner')!;
    bouton.click();
    fixture.detectChanges();
    const champ = e.querySelector('input.quantite') as HTMLInputElement;
    champ.value = '5';
    champ.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    Array.from(e.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Valider')!.click();
    fixture.detectChanges();
    expect(stock.appels).toEqual(['reapprovisionner BATTERIE 5']);
    expect(e.querySelector('[role=status]')?.textContent).toContain('7 en stock');
    expect(e.querySelector('[data-stock-bas]')).toBeNull();
  });

  it('la direction et le technicien consultent sans pouvoir réapprovisionner', () => {
    for (const role of ['DIRECTION', 'TECHNICIEN'] as Role[]) {
      const { e } = creer([role]);
      expect(Array.from(e.querySelectorAll('button')).some((b) => b.textContent?.trim() === 'Réapprovisionner')).toBe(false);
      expect(e.textContent).toContain('Batterie');
      TestBed.resetTestingModule();
    }
  });

  it('besoin prévisionnel : « Commander N batterie(s) » quand les alertes préventives dépassent le stock', () => {
    const { e } = creer(['OPERATEUR'], undefined, [prediction('A', 2, 10), prediction('B', 1.5, 50), prediction('C', 2.9, 20), prediction('D', 20, 10)]);
    const carte = e.querySelector('.besoin')!;
    expect(carte.textContent).toContain('Commander 1 batterie');
    expect(carte.textContent).toContain('3 Porteurs en alerte préventive batterie, pour 2 batteries en stock');
    expect(carte.textContent).toContain('Estimation indicative fondée sur les alertes préventives');
  });

  it('besoin prévisionnel : stock suffisant, ou carte masquée quand les prédictions sont illisibles', () => {
    expect(creer(['ADMIN'], undefined, [prediction('A', 2, 10)]).e.querySelector('.besoin')?.textContent).toContain('Stock de batteries suffisant');
    TestBed.resetTestingModule();
    expect(creer(['TECHNICIEN'], undefined, 'erreur').e.querySelector('.besoin')).toBeNull();
  });

  it('liste les derniers mouvements avec leur intervention', () => {
    const { e } = creer(['ADMIN']);
    expect(e.textContent).toContain('#51');
    expect(e.textContent).toContain('technicien');
    expect(e.textContent).toContain('-1');
  });
});
