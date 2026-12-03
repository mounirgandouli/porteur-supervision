import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { Alerte, PanneSimulee, Porteur } from '../../core/modeles';
import { AuthService } from '../../core/auth/auth.service';
import { authDeTest } from '../../core/auth/auth.testing';
import { Role } from '../../core/auth/permissions';
import { AlertesService } from '../../core/api/alertes.service';
import { SupervisionService } from '../../core/api/supervision.service';
import { DetailPorteurComponent } from './detail-porteur.component';
import { CommandesService } from '../../core/api/commandes.service';
import { commandesDeTest } from '../../core/api/commandes.testing';
import { InterventionsService } from '../../core/api/interventions.service';
import { interventionsDeTest } from '../../core/api/interventions.testing';
import { provideRouter } from '@angular/router';
import { IaService } from '../../core/api/ia.service';
import { iaDeTest } from '../../core/api/ia.testing';

function porteur(code: string, type: Porteur['type']): Porteur {
  return {
    code, type, ville: 'Sousse', latitude: 35.8, longitude: 10.6, statut: 'EN_SERVICE', statutParc: 'EN_SERVICE',
    raisons: [], derniereMesureAt: '2026-10-30T09:00:00Z', heureSimulee: '12:00', batteriePct: 80, productionW: 300,
    consommationW: 150, utilisateursWifi: 10, debitMbps: 60, ecranActif: true, temperatureC: 24,
    modeEconomie: false, contenuEcran: 'campagne-standard',
  };
}

describe('DetailPorteurComponent – section Démo', () => {
  let envois: { code: string; panne: PanneSimulee }[];
  let echec: boolean;

  function creer(p: Porteur, roles: Role[] = ['OPERATEUR']) {
    envois = [];
    echec = false;
    const supervision: Partial<SupervisionService> = {
      configurationDemo: () => of({ periodeEnvoiSecondes: 10, dureeParDefautEnvois: 20, dureeMaxEnvois: 720, maxCommandesGroupe: 200 }),
      forcerPanne: (code: string, panne: PanneSimulee) => {
        envois.push({ code, panne });
        return echec
          ? throwError(() => new HttpErrorResponse({ status: 503, error: { detail: 'Simulateur injoignable : broker MQTT non connecté' } }))
          : of({ porteurCode: code, panne, dureeTicks: 20 });
      },
    };
    TestBed.configureTestingModule({
      imports: [DetailPorteurComponent],
      providers: [
        { provide: IaService, useValue: iaDeTest() },
        { provide: SupervisionService, useValue: supervision },
        { provide: AlertesService, useValue: { actives: signal<Alerte[]>([]) } },
        { provide: AuthService, useValue: authDeTest(roles) },
        { provide: CommandesService, useValue: commandesDeTest() },
        { provide: InterventionsService, useValue: interventionsDeTest() },
        provideRouter([]),
      ],
    });
    const fixture = TestBed.createComponent(DetailPorteurComponent);
    fixture.componentRef.setInput('porteur', p);
    fixture.componentRef.setInput('mesures', []);
    fixture.detectChanges();
    return fixture;
  }

  function bouton(element: HTMLElement, libelle: string): HTMLButtonElement {
    return Array.from(element.querySelectorAll<HTMLButtonElement>('.boutons-demo button'))
      .find((b) => b.textContent?.trim() === libelle)!;
  }

  it('propose les boutons de démo et envoie la panne demandée pour ce Porteur', () => {
    const fixture = creer(porteur('TN-SOU-001', 'B'));
    const element: HTMLElement = fixture.nativeElement;
    expect(Array.from(element.querySelectorAll('.boutons-demo button')).map((b) => b.textContent?.trim()))
      .toEqual(['Panne batterie', 'Panne écran', 'Panne réseau', 'Panne capteurs météo', 'Réparer', 'Échec de la prochaine commande',
        'Dégradation lente de la batterie']);

    bouton(element, 'Panne batterie').click();
    bouton(element, 'Réparer').click();
    fixture.detectChanges();

    expect(envois).toEqual([{ code: 'TN-SOU-001', panne: 'BATTERIE' }, { code: 'TN-SOU-001', panne: 'AUCUNE' }]);
    expect(element.querySelector('.retour-demo')?.textContent).toContain('Restauration complète envoyée à TN-SOU-001');
  });

  it("affiche la durée réelle à partir de la période configurée du simulateur, pas d'un 5 s codé en dur", () => {
    const fixture = creer(porteur('TN-SOU-001', 'B'));   // période configurée : 10 s
    const element: HTMLElement = fixture.nativeElement;
    expect(Array.from(element.querySelectorAll('.options-demo option')).map((o) => o.textContent?.trim()).slice(-4))
      .toEqual(['200 secondes', '10 minutes', '30 minutes', '2 heures']);
    bouton(element, 'Panne batterie').click();
    fixture.detectChanges();
    expect(element.querySelector('.retour-demo')?.textContent).toContain('envoyée à TN-SOU-001 pour 200 secondes.');
  });

  it("pas de section Démo pour les profils en lecture seule", () => {
    for (const role of ['RESPONSABLE_FILIALE', 'TECHNICIEN', 'DIRECTION'] as Role[]) {
      TestBed.resetTestingModule();
      const fixture = creer(porteur('TN-SOU-004', 'B'), [role]);
      expect((fixture.nativeElement as HTMLElement).querySelector('.demo')).toBeNull();
    }
    TestBed.resetTestingModule();
    expect((creer(porteur('TN-SOU-004', 'B'), ['ADMIN']).nativeElement as HTMLElement).querySelector('.demo')).not.toBeNull();
  });

  it("désactive « Panne écran » pour un Porteur de type D", () => {
    const fixture = creer(porteur('TN-SOU-002', 'D'));
    const element: HTMLElement = fixture.nativeElement;
    expect(bouton(element, 'Panne écran').disabled).toBe(true);
    expect(bouton(element, 'Panne réseau').disabled).toBe(false);
  });

  it("« Échec de la prochaine commande » est envoyé comme une panne forcée", () => {
    const fixture = creer(porteur('TN-SOU-009', 'D'));
    const element: HTMLElement = fixture.nativeElement;
    bouton(element, 'Échec de la prochaine commande').click();
    fixture.detectChanges();
    expect(envois).toEqual([{ code: 'TN-SOU-009', panne: 'ECHEC_COMMANDE' }]);
    expect(element.querySelector('.retour-demo')?.textContent).toContain('La prochaine commande envoyée à TN-SOU-009 échouera');
  });

  it("affiche l'erreur renvoyée par l'API", () => {
    const fixture = creer(porteur('TN-SOU-003', 'A'));
    echec = true;
    const element: HTMLElement = fixture.nativeElement;
    bouton(element, 'Panne réseau').click();
    fixture.detectChanges();
    const retour = element.querySelector('.retour-demo')!;
    expect(retour.classList).toContain('erreur');
    expect(retour.textContent).toContain('Simulateur injoignable');
  });
});

describe('DetailPorteurComponent – mode économie', () => {
  function afficher(p: Porteur): HTMLElement {
    TestBed.configureTestingModule({
      imports: [DetailPorteurComponent],
      providers: [
        { provide: IaService, useValue: iaDeTest() },
        { provide: SupervisionService, useValue: { configurationDemo: () => of({ periodeEnvoiSecondes: 5, dureeParDefautEnvois: 20, dureeMaxEnvois: 720, maxCommandesGroupe: 200 }) } },
        { provide: AlertesService, useValue: { actives: signal<Alerte[]>([]) } },
        { provide: AuthService, useValue: authDeTest(['TECHNICIEN']) },
        { provide: CommandesService, useValue: commandesDeTest() },
        { provide: InterventionsService, useValue: interventionsDeTest() },
        provideRouter([]),
      ],
    });
    const fixture = TestBed.createComponent(DetailPorteurComponent);
    fixture.componentRef.setInput('porteur', p);
    fixture.componentRef.setInput('mesures', []);
    fixture.detectChanges();
    return fixture.nativeElement;
  }

  it('affiche le badge « Mode économie » seulement quand il est actif, et le contenu de l\'écran', () => {
    const actif = afficher({ ...porteur('TN-SOU-005', 'A'), modeEconomie: true, contenuEcran: 'promo-ramadan' });
    expect(actif.querySelector('.badge.economie')?.textContent).toContain('Mode économie');
    expect(actif.textContent).toContain('Promotion Ramadan');

    TestBed.resetTestingModule();
    expect(afficher(porteur('TN-SOU-006', 'A')).querySelector('.badge.economie')).toBeNull();
  });
});
