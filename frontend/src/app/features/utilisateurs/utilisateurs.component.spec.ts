import { TestBed } from '@angular/core/testing';
import { Observable, of } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { authDeTest } from '../../core/auth/auth.testing';
import { Role } from '../../core/auth/permissions';
import { Filiale, MotDePasseTemporaire, NouvelUtilisateur, Utilisateur, UtilisateursService } from '../../core/api/utilisateurs.service';
import { UtilisateursComponent } from './utilisateurs.component';

function compte(id: string, identifiant: string, role: Role, filiale: Filiale | null = null, actif = true): Utilisateur {
  return { id, identifiant, prenom: 'P', nom: 'N', email: `${identifiant}@demo.tn`, actif, role, filiale, creeLe: null };
}

describe('UtilisateursComponent', () => {
  let appels: string[];
  let creations: NouvelUtilisateur[];

  function creer() {
    appels = [];
    creations = [];
    // « id-test » : l'administrateur connecté (voir authDeTest)
    const comptes = [compte('id-test', 'admin', 'ADMIN'), compte('id-op', 'operateur', 'OPERATEUR'),
      compte('id-tpub', 'resp.tpub', 'RESPONSABLE_FILIALE', 'TPUB')];
    const temporaire = (u: Utilisateur): Observable<MotDePasseTemporaire> => of({ utilisateur: u, motDePasseTemporaire: 'Tmp#Mdp2026xyz' });
    const api: Partial<UtilisateursService> = {
      lister: () => of(comptes),
      creer: (d: NouvelUtilisateur) => {
        creations.push(d);
        return temporaire(compte('id-new', d.identifiant, d.role, d.filiale));
      },
      modifierRole: (id: string, role: Role, filiale: Filiale | null) => {
        appels.push(`role ${id} ${role} ${filiale}`);
        return of(compte(id, 'operateur', role, filiale));
      },
      desactiver: (id: string) => {
        appels.push(`desactiver ${id}`);
        return of(compte(id, 'operateur', 'OPERATEUR', null, false));
      },
      reinitialiserMotDePasse: (id: string) => {
        appels.push(`mdp ${id}`);
        return temporaire(compte(id, 'operateur', 'OPERATEUR'));
      },
    };
    TestBed.configureTestingModule({
      imports: [UtilisateursComponent],
      providers: [
        { provide: UtilisateursService, useValue: api },
        { provide: AuthService, useValue: authDeTest(['ADMIN']) },
      ],
    });
    const fixture = TestBed.createComponent(UtilisateursComponent);
    fixture.detectChanges();
    return fixture;
  }

  const ligne = (el: HTMLElement, identifiant: string) =>
    Array.from(el.querySelectorAll('tbody tr')).find((tr) => tr.querySelector('.code')?.textContent === identifiant)!;
  const bouton = (racine: Element, libelle: string) =>
    Array.from(racine.querySelectorAll<HTMLButtonElement>('button')).find((b) => b.textContent!.trim() === libelle)!;

  it('liste les comptes avec rôle, filiale et statut', () => {
    const el: HTMLElement = creer().nativeElement;
    expect(el.querySelectorAll('tbody tr')).toHaveLength(3);
    expect(ligne(el, 'resp.tpub').textContent).toContain('Responsable filiale · TPUB');
    expect(ligne(el, 'admin').textContent).toContain('vous');
  });

  it("on ne peut ni désactiver ni changer le rôle de son propre compte", () => {
    const el: HTMLElement = creer().nativeElement;
    expect(bouton(ligne(el, 'admin'), 'Désactiver').disabled).toBe(true);
    expect(bouton(ligne(el, 'admin'), 'Rôle').disabled).toBe(true);
    expect(bouton(ligne(el, 'operateur'), 'Désactiver').disabled).toBe(false);
  });

  it('la désactivation demande une confirmation', () => {
    const fixture = creer();
    const el: HTMLElement = fixture.nativeElement;
    bouton(ligne(el, 'operateur'), 'Désactiver').click();
    fixture.detectChanges();
    expect(appels).toEqual([]);
    expect(ligne(el, 'operateur').textContent).toContain('Désactiver operateur ?');

    bouton(ligne(el, 'operateur'), 'Confirmer').click();
    fixture.detectChanges();
    expect(appels).toEqual(['desactiver id-op']);
    expect(el.querySelector('.bandeau.succes')?.textContent).toContain('désactivé');
  });

  it('la réinitialisation affiche une fois le mot de passe temporaire', () => {
    const fixture = creer();
    const el: HTMLElement = fixture.nativeElement;
    bouton(ligne(el, 'operateur'), 'Mot de passe').click();
    fixture.detectChanges();
    bouton(ligne(el, 'operateur'), 'Confirmer').click();
    fixture.detectChanges();

    expect(appels).toEqual(['mdp id-op']);
    expect(el.querySelector('.secret')?.textContent).toBe('Tmp#Mdp2026xyz');
    bouton(el, "J'ai transmis le mot de passe").click();
    fixture.detectChanges();
    expect(el.querySelector('.secret')).toBeNull();
  });

  it("la création d'un responsable exige une filiale, puis affiche le mot de passe temporaire", () => {
    const fixture = creer();
    const el: HTMLElement = fixture.nativeElement;
    bouton(el, '+ Nouveau compte').click();
    fixture.detectChanges();
    const composant = fixture.componentInstance;
    composant.formCreation.setValue({ identifiant: 'resp.axgen', prenom: 'Aya', nom: 'B', email: 'aya@demo.tn',
      role: 'RESPONSABLE_FILIALE', filiale: null });
    fixture.detectChanges();
    composant.creer();
    fixture.detectChanges();
    expect(creations).toEqual([]);
    expect(el.textContent).toContain('Un responsable doit avoir une filiale.');

    composant.formCreation.controls.filiale.setValue('AXGEN');
    composant.creer();
    fixture.detectChanges();
    expect(creations).toEqual([{ identifiant: 'resp.axgen', prenom: 'Aya', nom: 'B', email: 'aya@demo.tn',
      role: 'RESPONSABLE_FILIALE', filiale: 'AXGEN' }]);
    expect(el.querySelector('.secret')?.textContent).toBe('Tmp#Mdp2026xyz');
  });

  it("la filiale n'est pas envoyée pour un autre rôle", () => {
    const fixture = creer();
    const composant = fixture.componentInstance;
    composant.ouvrirCreation();
    composant.formCreation.setValue({ identifiant: 'tech2', prenom: 'T', nom: 'D', email: 't2@demo.tn',
      role: 'TECHNICIEN', filiale: 'TPUB' });
    composant.creer();
    expect(creations[0].filiale).toBeNull();
  });

  it('changer le rôle en responsable demande la filiale avant d’enregistrer', () => {
    const fixture = creer();
    const composant = fixture.componentInstance;
    composant.modifier(compte('id-op', 'operateur', 'OPERATEUR'));
    composant.changerEdition({ role: 'RESPONSABLE_FILIALE' });
    composant.enregistrerRole();
    expect(appels).toEqual([]);
    composant.changerEdition({ filiale: 'AEROLINK' });
    composant.enregistrerRole();
    expect(appels).toEqual(['role id-op RESPONSABLE_FILIALE AEROLINK']);
  });
});
