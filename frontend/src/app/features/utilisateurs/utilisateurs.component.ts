import { Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Observable } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { LIBELLES_ROLE, ROLES, Role } from '../../core/auth/permissions';
import { messageErreur } from '../../core/api/parc.service';
import { FILIALES, Filiale, MotDePasseTemporaire, Utilisateur, UtilisateursService } from '../../core/api/utilisateurs.service';

type Action = 'desactiver' | 'reactiver' | 'motDePasse';

/**
 * Gestion des comptes (ADMIN) : création, rôle et filiale, désactivation (jamais de suppression),
 * mot de passe temporaire à changer à la première connexion.
 */
@Component({
  selector: 'app-utilisateurs',
  standalone: true,
  imports: [ReactiveFormsModule, DatePipe],
  templateUrl: './utilisateurs.component.html',
  styleUrl: './utilisateurs.component.css',
})
export class UtilisateursComponent {
  private readonly api = inject(UtilisateursService);
  private readonly auth = inject(AuthService);
  private readonly fb = inject(NonNullableFormBuilder);

  readonly comptes = signal<Utilisateur[]>([]);
  readonly charge = signal(false);
  readonly creationOuverte = signal(false);
  readonly edition = signal<{ id: string; role: Role; filiale: Filiale | null } | null>(null);
  readonly confirmation = signal<{ id: string; action: Action } | null>(null);
  readonly motDePasse = signal<MotDePasseTemporaire | null>(null);
  readonly copie = signal(false);
  readonly enCours = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);

  readonly roles = ROLES;
  readonly libellesRole = LIBELLES_ROLE;
  readonly filiales = FILIALES;
  readonly moi = computed(() => this.auth.utilisateur()?.id ?? null);

  readonly formCreation = this.fb.group({
    identifiant: ['', [Validators.required, Validators.pattern(/^[A-Za-z0-9][A-Za-z0-9._-]{2,49}$/)]],
    prenom: ['', [Validators.required, Validators.maxLength(100)]],
    nom: ['', [Validators.required, Validators.maxLength(100)]],
    email: ['', [Validators.required, Validators.email]],
    role: ['OPERATEUR' as Role, Validators.required],
    filiale: [null as Filiale | null],
  });

  constructor() {
    this.charger();
  }

  estMoi(u: Utilisateur): boolean {
    return u.id === this.moi();
  }

  ouvrirCreation(): void {
    this.formCreation.reset({ role: 'OPERATEUR', filiale: null });
    this.creationOuverte.set(true);
    this.erreur.set(null);
  }

  /** La filiale n'a de sens (et n'est exigée) que pour un responsable. */
  filialeManquante(role: Role | null | undefined, filiale: Filiale | null | undefined): boolean {
    return role === 'RESPONSABLE_FILIALE' && !filiale;
  }

  creer(): void {
    const v = this.formCreation.getRawValue();
    if (this.formCreation.invalid || this.filialeManquante(v.role, v.filiale)) {
      this.formCreation.markAllAsTouched();
      return;
    }
    const demande = { ...v, filiale: v.role === 'RESPONSABLE_FILIALE' ? v.filiale : null };
    this.executer(this.api.creer(demande), (r) => {
      this.creationOuverte.set(false);
      this.afficherMotDePasse(r);
      return `Compte ${r.utilisateur.identifiant} créé.`;
    });
  }

  modifier(u: Utilisateur): void {
    this.edition.set({ id: u.id, role: u.role ?? 'OPERATEUR', filiale: u.filiale });
    this.confirmation.set(null);
  }

  changerEdition(modification: Partial<{ role: Role; filiale: Filiale | null }>): void {
    this.edition.update((e) => (e ? { ...e, ...modification } : e));
  }

  enregistrerRole(): void {
    const e = this.edition();
    if (!e || this.filialeManquante(e.role, e.filiale)) {
      return;
    }
    const filiale = e.role === 'RESPONSABLE_FILIALE' ? e.filiale : null;
    this.executer(this.api.modifierRole(e.id, e.role, filiale), (u) => {
      this.edition.set(null);
      return `Rôle de ${u.identifiant} : ${LIBELLES_ROLE[u.role!]}${u.filiale ? ' · ' + u.filiale : ''}.`;
    });
  }

  demander(u: Utilisateur, action: Action): void {
    this.confirmation.set({ id: u.id, action });
    this.edition.set(null);
  }

  confirmer(u: Utilisateur): void {
    const c = this.confirmation();
    if (!c) {
      return;
    }
    switch (c.action) {
      case 'desactiver':
        this.executer(this.api.desactiver(u.id), () => `Compte ${u.identifiant} désactivé : il ne peut plus se connecter.`);
        break;
      case 'reactiver':
        this.executer(this.api.reactiver(u.id), () => `Compte ${u.identifiant} réactivé.`);
        break;
      case 'motDePasse':
        this.executer(this.api.reinitialiserMotDePasse(u.id), (r) => {
          this.afficherMotDePasse(r);
          return `Mot de passe de ${u.identifiant} réinitialisé.`;
        });
        break;
    }
  }

  copierMotDePasse(): void {
    const m = this.motDePasse();
    if (m && navigator.clipboard) {
      void navigator.clipboard.writeText(m.motDePasseTemporaire).then(() => this.copie.set(true));
    }
  }

  fermerMotDePasse(): void {
    this.motDePasse.set(null);
  }

  private afficherMotDePasse(r: MotDePasseTemporaire): void {
    this.copie.set(false);
    this.motDePasse.set(r);
  }

  private executer<T>(appel: Observable<T>, succes: (resultat: T) => string): void {
    this.enCours.set(true);
    this.erreur.set(null);
    this.succes.set(null);
    appel.subscribe({
      next: (resultat) => {
        this.succes.set(succes(resultat));
        this.enCours.set(false);
        this.confirmation.set(null);
        this.charger();
      },
      error: (e) => {
        this.erreur.set(messageErreur(e));
        this.enCours.set(false);
        this.confirmation.set(null);
      },
    });
  }

  private charger(): void {
    this.api.lister().subscribe({
      next: (comptes) => {
        this.comptes.set(comptes);
        this.charge.set(true);
      },
      error: (e) => this.erreur.set(messageErreur(e)),
    });
  }
}
