import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { CampagnesService, messageErreurCampagne } from '../../core/api/campagnes.service';
import { Annonceur, Campagne, LIBELLES_STATUT_CAMPAGNE, STATUTS_CAMPAGNE, StatutCampagne } from '../../core/modeles';

/**
 * Campagnes d'affichage TPUB (BF12) : liste filtrable par statut, annonceur et ville, avec accès à la fiche de chaque
 * campagne et à la création. Lecture pour ADMIN, OPERATEUR, DIRECTION et le responsable TPUB ; gestion pour ADMIN et TPUB.
 */
@Component({
  selector: 'app-campagnes',
  standalone: true,
  imports: [DatePipe, DecimalPipe, FormsModule, RouterLink],
  templateUrl: './campagnes.component.html',
  styleUrl: './campagnes.component.css',
})
export class CampagnesComponent implements OnInit {
  private readonly api = inject(CampagnesService);
  readonly auth = inject(AuthService);

  readonly campagnes = signal<Campagne[]>([]);
  readonly annonceurs = signal<Annonceur[]>([]);
  readonly charge = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly filtreStatut = signal<StatutCampagne | null>(null);
  readonly filtreAnnonceur = signal<number | null>(null);
  readonly filtreVille = signal('');

  readonly statuts = STATUTS_CAMPAGNE;
  readonly libellesStatut = LIBELLES_STATUT_CAMPAGNE;
  readonly peutGerer = computed(() => this.auth.permissions().gererCampagnes);

  ngOnInit(): void {
    this.api.annonceurs().subscribe({ next: (a) => this.annonceurs.set(a), error: () => undefined });
    this.charger();
  }

  charger(): void {
    this.charge.set(true);
    this.erreur.set(null);
    this.api
      .campagnes({ statut: this.filtreStatut(), annonceur: this.filtreAnnonceur(), ville: this.filtreVille().trim() || null })
      .subscribe({
        next: (liste) => {
          this.campagnes.set(liste);
          this.charge.set(false);
        },
        error: (e) => {
          this.erreur.set(messageErreurCampagne(e));
          this.charge.set(false);
        },
      });
  }

  choisirStatut(valeur: string): void {
    this.filtreStatut.set((valeur || null) as StatutCampagne | null);
    this.charger();
  }

  choisirAnnonceur(valeur: string): void {
    this.filtreAnnonceur.set(valeur ? Number(valeur) : null);
    this.charger();
  }

  choisirVille(valeur: string): void {
    this.filtreVille.set(valeur);
    this.charger();
  }

  creneaux(c: Campagne): string {
    return c.creneaux.map((x) => `${x.debut}–${x.fin}`).join(', ');
  }
}
