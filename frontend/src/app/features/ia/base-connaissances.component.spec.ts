import { TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { IaService } from '../../core/api/ia.service';
import { DocumentConnaissance } from '../../core/modeles';
import { BaseConnaissancesComponent } from './base-connaissances.component';

const doc = (id: number, source: string, origine: DocumentConnaissance['origine'] = 'DOCUMENTATION', porteurCode: string | null = null): DocumentConnaissance =>
  ({ id, source, titre: source, origine, porteurCode, passages: 3, date: '2026-11-22T17:00:00Z' });

describe('BaseConnaissancesComponent', () => {
  function creer(api: Partial<Record<keyof IaService, unknown>>) {
    TestBed.configureTestingModule({ imports: [BaseConnaissancesComponent], providers: [{ provide: IaService, useValue: api }] });
    const f = TestBed.createComponent(BaseConnaissancesComponent);
    f.detectChanges();
    return f;
  }
  const saisir = (e: HTMLElement, sel: string, valeur: string) => {
    const champ = e.querySelector(sel) as HTMLInputElement | HTMLTextAreaElement;
    champ.value = valeur;
    champ.dispatchEvent(new Event('input'));
  };

  it('liste les documents avec leur type', () => {
    const f = creer({ documents: () => of([doc(1, 'alertes.md'), doc(2, 'Intervention #12', 'RETOUR_EXPERIENCE', 'TN-SOU-001')]) });
    const e: HTMLElement = f.nativeElement;
    expect(e.textContent).toContain('Documents (2)');
    expect(e.textContent).toContain('alertes.md');
    expect(e.textContent).toContain("Retour d'expérience");
    expect(e.textContent).toContain('TN-SOU-001');
  });

  it('ajoute un document puis recharge la liste', () => {
    const ajouterDocument = jest.fn().mockReturnValue(of(doc(3, 'cablage.md')));
    const documents = jest.fn().mockReturnValue(of([]));
    const f = creer({ documents, ajouterDocument });
    const e: HTMLElement = f.nativeElement;
    expect((e.querySelector('form button') as HTMLButtonElement).disabled).toBe(true);
    saisir(e, 'input[type=text]', 'cablage.md');
    saisir(e, 'textarea', '# Câblage\n\n## Routeur\n\nLe routeur se redémarre à distance.');
    f.detectChanges();
    (e.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    f.detectChanges();
    expect(ajouterDocument).toHaveBeenCalledWith('cablage.md', expect.stringContaining('# Câblage'));
    expect(documents).toHaveBeenCalledTimes(2);
    expect(e.querySelector('[role=status]')?.textContent).toContain('cablage.md');
  });

  it('refus 409 : message explicite', () => {
    const f = creer({ documents: () => of([]), ajouterDocument: () => throwError(() => new HttpErrorResponse({ status: 409 })) });
    const e: HTMLElement = f.nativeElement;
    saisir(e, 'input[type=text]', 'cablage.md');
    saisir(e, 'textarea', 'texte');
    f.detectChanges();
    (e.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit'));
    f.detectChanges();
    expect(e.querySelector('[role=alert]')?.textContent).toContain('existe déjà');
  });

  it('supprime après confirmation seulement', () => {
    const supprimerDocument = jest.fn().mockReturnValue(of(undefined));
    const f = creer({ documents: () => of([doc(1, 'alertes.md')]), supprimerDocument });
    const e: HTMLElement = f.nativeElement;
    const bouton = e.querySelector('button.danger') as HTMLButtonElement;
    jest.spyOn(window, 'confirm').mockReturnValueOnce(false);
    bouton.click();
    expect(supprimerDocument).not.toHaveBeenCalled();
    jest.spyOn(window, 'confirm').mockReturnValueOnce(true);
    bouton.click();
    expect(supprimerDocument).toHaveBeenCalledWith(1);
  });
});
