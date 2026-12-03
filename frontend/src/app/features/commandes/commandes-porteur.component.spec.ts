import { TestBed } from '@angular/core/testing';
import { throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { Commande, DemandeCommande, Porteur, StatutCommande } from '../../core/modeles';
import { AuthService } from '../../core/auth/auth.service';
import { authDeTest } from '../../core/auth/auth.testing';
import { Role } from '../../core/auth/permissions';
import { CommandesService } from '../../core/api/commandes.service';
import { commandesDeTest } from '../../core/api/commandes.testing';
import { CommandesPorteurComponent } from './commandes-porteur.component';
import { provideRouter } from '@angular/router';

function commande(id: number, code: string, statut: StatutCommande): Commande {
  return {
    id, porteurCode: code, type: 'REDEMARRER_COEUR', parametres: { coeur: 'ECRAN' }, statut, auteur: 'operateur',
    creeLe: '2026-10-30T10:00:00Z', dateEnvoi: null, dateAccuse: null, dateFin: null,
    message: statut === 'EXECUTEE' ? 'Écran redémarré : panne réparée' : null,
  };
}

function porteur(p: Partial<Porteur> = {}): Porteur {
  return {
    code: 'TN-SOU-001', type: 'A', ville: 'Sousse', latitude: 35.8, longitude: 10.6, statut: 'DEGRADE', statutParc: 'EN_SERVICE',
    raisons: [], derniereMesureAt: '2026-10-30T09:00:00Z', heureSimulee: '12:00', batteriePct: 80, productionW: 300,
    consommationW: 150, utilisateursWifi: 10, debitMbps: 60, ecranActif: false, temperatureC: 24,
    modeEconomie: false, contenuEcran: 'campagne-standard', ...p,
  };
}

describe('CommandesPorteurComponent', () => {
  let envois: DemandeCommande[];
  let service: ReturnType<typeof commandesDeTest>;

  function creer(p: Porteur, roles: Role[] = ['OPERATEUR'], reponse?: () => ReturnType<CommandesService['envoyer']>) {
    envois = [];
    service = commandesDeTest(envois, reponse);
    TestBed.configureTestingModule({
      imports: [CommandesPorteurComponent],
      providers: [
        { provide: CommandesService, useValue: service },
        { provide: AuthService, useValue: authDeTest(roles) },
        provideRouter([]),
      ],
    });
    const fixture = TestBed.createComponent(CommandesPorteurComponent);
    fixture.componentRef.setInput('porteur', p);
    fixture.detectChanges();
    return fixture;
  }

  const libelles = (e: HTMLElement) => Array.from(e.querySelectorAll('.actions button')).map((b) => b.textContent?.trim());
  const bouton = (e: HTMLElement, texte: string) =>
    Array.from(e.querySelectorAll<HTMLButtonElement>('button')).find((b) => b.textContent?.trim() === texte)!;

  it("propose les actions d'un Porteur avec écran et demande confirmation avant l'envoi", () => {
    const fixture = creer(porteur());
    const e: HTMLElement = fixture.nativeElement;
    expect(libelles(e)).toEqual(["Redémarrer l'écran", 'Redémarrer le routeur', 'Redémarrer les capteurs', 'Activer le mode économie']);
    expect(e.querySelector('.contenu select')).not.toBeNull();

    bouton(e, "Redémarrer l'écran").click();
    fixture.detectChanges();
    expect(envois).toHaveLength(0);
    expect(e.querySelector('.confirmation')?.textContent).toContain("Envoyer « Redémarrer l'écran » à TN-SOU-001 ?");

    bouton(e, 'Confirmer').click();
    fixture.detectChanges();
    expect(envois).toEqual([{ porteurCode: 'TN-SOU-001', type: 'REDEMARRER_COEUR', parametres: { coeur: 'ECRAN' } }]);
    expect(e.querySelector('.confirmation')).toBeNull();
  });

  it("n'envoie rien si l'on annule", () => {
    const fixture = creer(porteur());
    const e: HTMLElement = fixture.nativeElement;
    bouton(e, 'Redémarrer le routeur').click();
    fixture.detectChanges();
    bouton(e, 'Annuler').click();
    fixture.detectChanges();
    expect(envois).toHaveLength(0);
    expect(e.querySelector('.confirmation')).toBeNull();
  });

  it('envoie le contenu choisi', () => {
    const fixture = creer(porteur());
    const e: HTMLElement = fixture.nativeElement;
    const select = e.querySelector<HTMLSelectElement>('.contenu select')!;
    select.value = 'meteo-locale';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    bouton(e, 'Afficher').click();
    fixture.detectChanges();
    expect(e.querySelector('.confirmation')?.textContent).toContain('« Afficher « Météo locale » »');
    bouton(e, 'Confirmer').click();
    expect(envois[0]).toEqual({ porteurCode: 'TN-SOU-001', type: 'CHANGER_CONTENU_ECRAN', parametres: { contenuId: 'meteo-locale' } });
  });

  it("pas de commande d'écran pour un type D, et le mode économie se désactive s'il est actif", () => {
    const e: HTMLElement = creer(porteur({ type: 'D', modeEconomie: true, contenuEcran: null })).nativeElement;
    expect(libelles(e)).toEqual(['Redémarrer le routeur', 'Redémarrer les capteurs', 'Désactiver le mode économie']);
    expect(e.querySelector('.contenu')).toBeNull();
  });

  it('aucune action pour un Porteur hors ligne ou en maintenance', () => {
    let e: HTMLElement = creer(porteur({ statut: 'HORS_LIGNE' })).nativeElement;
    expect(e.querySelector('.actions')).toBeNull();
    expect(e.textContent).toContain('hors ligne');

    TestBed.resetTestingModule();
    e = creer(porteur({ statutParc: 'EN_MAINTENANCE' })).nativeElement;
    expect(e.querySelector('.actions')).toBeNull();
    expect(e.textContent).toContain('en maintenance');
  });

  it("les profils en lecture seule voient l'historique mais pas les actions", () => {
    for (const role of ['RESPONSABLE_FILIALE', 'TECHNICIEN', 'DIRECTION'] as Role[]) {
      TestBed.resetTestingModule();
      const fixture = creer(porteur(), [role]);
      service.parPorteur.set({ 'TN-SOU-001': [commande(4, 'TN-SOU-001', 'EXECUTEE')] });
      fixture.detectChanges();
      const e: HTMLElement = fixture.nativeElement;
      expect(e.querySelector('.actions')).toBeNull();
      expect(e.querySelector('.historique')?.textContent).toContain('Exécutée');
    }
  });

  it("suit le statut en temps réel et bloque un nouvel envoi tant qu'une commande est en cours", () => {
    const fixture = creer(porteur());
    const e: HTMLElement = fixture.nativeElement;
    service.parPorteur.set({ 'TN-SOU-001': [commande(7, 'TN-SOU-001', 'ACCUSEE')] });
    fixture.detectChanges();
    expect(e.querySelector('.historique .statut')?.textContent).toBe('Reçue par le Porteur');
    expect(bouton(e, 'Redémarrer le routeur').disabled).toBe(true);

    service.parPorteur.set({ 'TN-SOU-001': [commande(7, 'TN-SOU-001', 'EXECUTEE')] });
    fixture.detectChanges();
    expect(e.querySelector('.historique .statut')?.textContent).toBe('Exécutée');
    expect(e.querySelector('.historique')?.textContent).toContain('Écran redémarré : panne réparée');
    expect(bouton(e, 'Redémarrer le routeur').disabled).toBe(false);
  });

  it('propose une intervention pré-remplie sur une commande échouée ou expirée, pas sur une commande réussie', () => {
    const fixture = creer(porteur());
    const echouee = { ...commande(8, 'TN-SOU-001', 'ECHOUEE'), message: 'Redémarrage sans effet : batterie défectueuse' };
    service.parPorteur.set({ 'TN-SOU-001': [echouee, commande(7, 'TN-SOU-001', 'EXECUTEE')] });
    fixture.detectChanges();
    const liens = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll<HTMLAnchorElement>('a.intervention'));
    expect(liens).toHaveLength(1);
    const url = new URL(liens[0].href, 'http://localhost');
    expect(url.pathname).toBe('/interventions');
    expect(url.searchParams.get('porteur')).toBe('TN-SOU-001');
    expect(url.searchParams.get('commande')).toBe('8');
    expect(url.searchParams.get('description')).toContain('batterie défectueuse');

    TestBed.resetTestingModule();
    const lecture = creer(porteur(), ['TECHNICIEN']);
    service.parPorteur.set({ 'TN-SOU-001': [echouee] });
    lecture.detectChanges();
    expect((lecture.nativeElement as HTMLElement).querySelector('a.intervention')).toBeNull();
  });

  it("affiche le refus renvoyé par l'API", () => {
    const fixture = creer(porteur(), ['ADMIN'], () => throwError(() => new HttpErrorResponse({
      status: 409, error: { detail: 'Le Porteur TN-SOU-001 est hors ligne : il ne recevrait pas la commande' } })));
    const e: HTMLElement = fixture.nativeElement;
    bouton(e, 'Redémarrer les capteurs').click();
    fixture.detectChanges();
    bouton(e, 'Confirmer').click();
    fixture.detectChanges();
    expect(e.querySelector('.erreur')?.textContent).toContain('est hors ligne');
  });
});
