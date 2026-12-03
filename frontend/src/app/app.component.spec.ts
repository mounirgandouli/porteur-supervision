import { TestBed } from '@angular/core/testing';
import { computed, signal } from '@angular/core';
import { provideRouter } from '@angular/router';
import { AppComponent } from './app.component';
import { AuthService } from './core/auth/auth.service';
import { authDeTest } from './core/auth/auth.testing';
import { Role } from './core/auth/permissions';
import { AlertesService } from './core/api/alertes.service';
import { IncidentsService } from './core/api/incidents.service';

describe('AppComponent – en-tête selon le rôle', () => {
  let demarrage: jest.Mock;

  function creer(roles: Role[], filiale: string | null = null) {
    demarrage = jest.fn();
    TestBed.configureTestingModule({
      imports: [AppComponent],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: authDeTest(roles, filiale) },
        {
          provide: AlertesService,
          useValue: {
            demarrer: demarrage,
            notifications: signal([]),
            nonAcquittees: computed(() => 0),
            critiqueNonAcquittee: computed(() => false),
            fermerNotification: () => undefined,
          },
        },
        {
          provide: IncidentsService,
          useValue: {
            demarrer: jest.fn(),
            notifications: signal([]),
            nonAcquittes: computed(() => 0),
            critiqueNonAcquitte: computed(() => false),
            fermerNotification: () => undefined,
          },
        },
      ],
    });
    const fixture = TestBed.createComponent(AppComponent);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  function liens(element: HTMLElement): string[] {
    return Array.from(element.querySelectorAll('nav a'))
      .map((a) => a.textContent!.replace(/\s+/g, ' ').trim())
      .filter((t) => !t.startsWith('Alertes'));
  }

  it("l'administrateur voit tous les menus, dont les utilisateurs", () => {
    expect(liens(creer(['ADMIN'])))
      .toEqual(['Supervision', 'Tableau de bord', 'Espaces filiales', 'Interventions', 'Stock', 'Incidents', 'Campagnes', 'Gestion du parc', "Règles d'alerte",
        'IA', 'Base de connaissances', 'Utilisateurs', 'Supervision technique']);
  });

  it("l'opérateur voit le parc et les règles, pas les utilisateurs", () => {
    expect(liens(creer(['OPERATEUR']))).toEqual(['Supervision', 'Interventions', 'Stock', 'Incidents', 'Campagnes', 'Gestion du parc', "Règles d'alerte"]);
  });

  it('un responsable a un menu réduit : son espace, ses rapports, ses interventions', () => {
    const tpub = creer(['RESPONSABLE_FILIALE'], 'TPUB');
    expect(liens(tpub)).toEqual(['Mes écrans', 'Mes rapports', 'Campagnes', 'Interventions', 'Incidents']);
    expect(tpub.querySelector('.compteur')?.getAttribute('href')).toBe('/mon-espace#alertes');
    TestBed.resetTestingModule();
    expect(liens(creer(['RESPONSABLE_FILIALE'], 'TPOT'))).toEqual(['Mes opérations', 'Mes rapports', 'Interventions', 'Incidents']);
    TestBed.resetTestingModule();
    expect(liens(creer(['RESPONSABLE_FILIALE'], 'ANEO'))[0]).toBe('Ma météo');
  });

  it('le technicien a « Mes interventions », la direction consulte les interventions', () => {
    const technicien = creer(['TECHNICIEN']);
    expect(liens(technicien)).toEqual(['Supervision', 'Mes interventions', 'Stock', 'Mes incidents']);
    expect(technicien.querySelector('nav a')?.getAttribute('href')).toBe('/supervision');
    TestBed.resetTestingModule();
    const direction = creer(['DIRECTION']);
    expect(liens(direction)).toEqual(['Supervision', 'Tableau de bord', 'Espaces filiales', 'Interventions', 'Stock', 'Incidents', 'Campagnes']);
    expect(direction.querySelector('nav a')?.getAttribute('href')).toBe('/supervision');
  });

  it("le technicien n'a ni compteur d'alertes ni connexion temps réel aux alertes", () => {
    const technicien = creer(['TECHNICIEN']);
    expect(technicien.querySelector('.compteur')).toBeNull();
    expect(demarrage).not.toHaveBeenCalled();
    TestBed.resetTestingModule();
    const operateur = creer(['OPERATEUR']);
    expect(operateur.querySelector('.compteur')?.textContent).toContain('Alertes');
    expect(demarrage).toHaveBeenCalledTimes(1);
  });

  it("affiche le nom, le rôle, la filiale et le bouton de déconnexion", () => {
    const element = creer(['RESPONSABLE_FILIALE'], 'AEROLINK');
    expect(element.querySelector('.identite strong')?.textContent).toBe('Utilisateur de test');
    expect(element.querySelector('.role')?.textContent).toBe('Responsable filiale · AEROLINK');
    expect(element.querySelector('.deconnexion')?.textContent).toContain('Déconnexion');
  });
});
