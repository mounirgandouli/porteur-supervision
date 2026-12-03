import { TestBed } from '@angular/core/testing';
import { InterventionsService } from '../../core/api/interventions.service';
import { intervention, interventionsDeTest } from '../../core/api/interventions.testing';
import { MesInterventionsComponent } from './mes-interventions.component';
import { IaService } from '../../core/api/ia.service';
import { StockService } from '../../core/api/stock.service';
import { piece, stockDeTest } from '../../core/api/stock.testing';
import { iaDeTest } from '../../core/api/ia.testing';

describe('MesInterventionsComponent', () => {
  let api: ReturnType<typeof interventionsDeTest>;

  function creer() {
    api = interventionsDeTest([
      intervention(1, { statut: 'PLANIFIEE', priorite: 'NORMALE', titre: 'Contrôle' }),
      intervention(2, { statut: 'EN_COURS', priorite: 'URGENTE', titre: 'Batterie défectueuse', porteurCode: 'TN-BIZ-001' }),
      intervention(3, { statut: 'TERMINEE', titre: 'Ancienne', rapport: 'Fait' }),
    ]);
    TestBed.configureTestingModule({
      imports: [MesInterventionsComponent],
      providers: [
        { provide: IaService, useValue: iaDeTest() }, { provide: InterventionsService, useValue: api },
        { provide: StockService, useValue: stockDeTest([piece('BATTERIE', 'Batterie', 3, 2), piece('ECRAN', 'Écran', 4, 2)]) }],
    });
    const fixture = TestBed.createComponent(MesInterventionsComponent);
    fixture.detectChanges();
    return fixture;
  }

  const bouton = (e: HTMLElement, texte: string) =>
    Array.from(e.querySelectorAll<HTMLButtonElement>('button')).find((b) => b.textContent?.trim() === texte)!;

  it("liste d'abord l'intervention en cours, puis les planifiées ; les terminées à part", () => {
    const e: HTMLElement = creer().nativeElement;
    const titres = Array.from(e.querySelectorAll('.cartes')[0].querySelectorAll('h3')).map((h) => h.textContent?.trim());
    expect(titres).toEqual(['TN-BIZ-001 · Batterie défectueuse', 'TN-SOU-001 · Contrôle']);
    expect(e.querySelectorAll('.cartes')[1].textContent).toContain('Ancienne');
  });

  it('démarre après confirmation', () => {
    const fixture = creer();
    const e: HTMLElement = fixture.nativeElement;
    bouton(e, 'Démarrer').click();
    fixture.detectChanges();
    expect(api.appels).toEqual([]);
    expect(e.querySelector('.confirmation')?.textContent).toContain("Démarrer l'intervention sur TN-SOU-001 ?");
    bouton(e, 'Confirmer').click();
    fixture.detectChanges();
    expect(api.appels).toEqual(['demarrer 1']);
    expect(e.querySelector('.bandeau.succes')?.textContent).toContain('Intervention #1 démarrée');
  });

  it('termine seulement avec un rapport suffisant', () => {
    const fixture = creer();
    const e: HTMLElement = fixture.nativeElement;
    bouton(e, 'Terminer').click();
    fixture.detectChanges();
    const valider = bouton(e, 'Valider la fin');
    expect(valider.disabled).toBe(true);

    const rapport = e.querySelector<HTMLTextAreaElement>('textarea')!;
    rapport.value = 'ok';
    rapport.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(bouton(e, 'Valider la fin').disabled).toBe(true);

    rapport.value = 'Module batterie remplacé, essais OK';
    rapport.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    bouton(e, 'Valider la fin').click();
    expect(api.appels).toEqual(['terminer 2 Module batterie remplacé, essais OK']);
  });

  it('déclare les pièces utilisées : la batterie choisie part avec la fin de l\'intervention', () => {
    const fixture = creer();
    const e: HTMLElement = fixture.nativeElement;
    bouton(e, 'Terminer').click();
    fixture.detectChanges();
    expect(e.querySelector('.pieces-utilisees')?.textContent).toContain('Pièces de rechange utilisées');
    bouton(e, 'Ajouter une pièce').click();
    fixture.detectChanges();
    expect(e.querySelector('.ligne-piece select')?.textContent).toContain('Batterie (3 en stock)');
    const rapport = e.querySelector<HTMLTextAreaElement>('textarea')!;
    rapport.value = 'Batterie remplacée, charge revenue à 80 %, Porteur remis en service';
    rapport.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    bouton(e, 'Valider la fin').click();
    expect(api.appels).toEqual(['terminer 2 Batterie remplacée, charge revenue à 80 %, Porteur remis en service | 1 BATTERIE']);
  });

  it('retire une pièce déclarée par erreur : la fin part sans pièce', () => {
    const fixture = creer();
    const e: HTMLElement = fixture.nativeElement;
    bouton(e, 'Terminer').click();
    fixture.detectChanges();
    bouton(e, 'Ajouter une pièce').click();
    fixture.detectChanges();
    bouton(e, 'Retirer').click();
    fixture.detectChanges();
    expect(e.querySelector('.ligne-piece')).toBeNull();
  });
});
