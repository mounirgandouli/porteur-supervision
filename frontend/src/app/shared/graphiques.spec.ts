import { TestBed } from '@angular/core/testing';
import { GraphiqueBarresComponent } from './graphique-barres.component';
import { GraphiqueCourbesComponent, graduations } from './graphique-courbes.component';

describe('Graphiques SVG', () => {
  it('graduations rondes', () => {
    expect(graduations(100)).toEqual([0, 25, 50, 75, 100]);
    expect(graduations(7.1)).toEqual([0, 2, 4, 6, 8]);
    expect(graduations(0)).toEqual([0, 0.25, 0.5, 0.75, 1]);
  });

  it('courbes : une trace par série, interrompue là où il manque une donnée', () => {
    const f = TestBed.createComponent(GraphiqueCourbesComponent);
    f.componentRef.setInput('titre', 'Évolution');
    f.componentRef.setInput('categories', ['a', 'b', 'c', 'd']);
    f.componentRef.setInput('series', [
      { nom: 'S1', couleur: '#000', valeurs: [1, 2, null, 4] },
      { nom: 'S2', couleur: '#f00', valeurs: [3, 3, 3, 3] },
    ]);
    f.detectChanges();
    const e: HTMLElement = f.nativeElement;
    const chemins = Array.from(e.querySelectorAll('path')).map((p) => p.getAttribute('d')!);
    expect(chemins).toHaveLength(2);
    expect(chemins[0].match(/M/g)).toHaveLength(2);
    expect(e.querySelectorAll('circle')).toHaveLength(7);
    expect(e.querySelector('.legende')?.textContent).toContain('S2');
  });

  it("barres : une barre par valeur connue, avec l'infobulle", () => {
    const f = TestBed.createComponent(GraphiqueBarresComponent);
    f.componentRef.setInput('titre', 'Par ville');
    f.componentRef.setInput('categories', ['Sousse', 'Tunis']);
    f.componentRef.setInput('series', [{ nom: 'Production', couleur: '#0a0', valeurs: [7.1, null] }]);
    f.componentRef.setInput('unite', 'kWh');
    f.detectChanges();
    const barres = (f.nativeElement as HTMLElement).querySelectorAll('rect.barre');
    expect(barres).toHaveLength(1);
    expect(barres[0].querySelector('title')?.textContent).toBe('Production · Sousse : 7.1 kWh');
  });
});
