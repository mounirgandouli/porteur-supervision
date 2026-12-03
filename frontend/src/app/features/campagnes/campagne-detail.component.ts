import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { CampagnesService, conflitsDe, messageErreurCampagne } from '../../core/api/campagnes.service';
import {
  Annonceur,
  ApercuCampagne,
  Campagne,
  ConflitCampagne,
  CreneauCampagne,
  DemandeCampagne,
  ResultatsCampagne,
} from '../../core/modeles';

/**
 * Fiche d'une campagne (BF12) : formulaire (brouillon), visuel, vérification des conflits avant validation, écrans figés,
 * transitions (valider, suspendre, reprendre…) et, une fois la campagne lancée, résultats de diffusion et rapport PDF.
 */
@Component({
  selector: 'app-campagne-detail',
  standalone: true,
  imports: [DatePipe, DecimalPipe, FormsModule, RouterLink],
  templateUrl: './campagne-detail.component.html',
  styleUrl: './campagnes.component.css',
})
export class CampagneDetailComponent implements OnInit, OnDestroy {
  private readonly api = inject(CampagnesService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  readonly auth = inject(AuthService);

  readonly campagne = signal<Campagne | null>(null);
  readonly annonceurs = signal<Annonceur[]>([]);
  annonceurConnu(id: number): boolean {
    return this.annonceurs().some((a) => a.id === id);
  }
  readonly apercu = signal<ApercuCampagne | null>(null);
  readonly conflits = signal<ConflitCampagne[]>([]);
  readonly resultats = signal<ResultatsCampagne | null>(null);
  readonly visuelUrl = signal<string | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly occupe = signal(false);

  readonly peutGerer = computed(() => this.auth.permissions().gererCampagnes);
  readonly nouvelle = computed(() => this.campagne() === null);
  /** Le formulaire n'est modifiable que sur un brouillon (ou une nouvelle campagne) par un gestionnaire. */
  readonly modifiable = computed(() => this.peutGerer() && (this.campagne() === null || this.campagne()!.statut === 'BROUILLON'));

  annonceurId: number | null = null;
  titre = '';
  dateDebut = '';
  dateFin = '';
  creneaux: CreneauCampagne[] = [{ debut: '18:00', fin: '20:00' }];
  villesTexte = '';
  typeA = false;
  typeB = false;
  typeC = false;
  porteursTexte = '';
  nouvelleFin = '';

  ngOnInit(): void {
    this.api.annonceurs().subscribe({ next: (a) => this.annonceurs.set(a.filter((x) => x.actif)), error: () => undefined });
    const id = this.route.snapshot.paramMap.get('id');
    if (id && id !== 'nouvelle') {
      this.charger(Number(id));
    }
  }

  ngOnDestroy(): void {
    this.libererVisuel();
  }

  private charger(id: number): void {
    this.api.campagne(id).subscribe({
      next: (c) => this.appliquer(c),
      error: (e) => this.erreur.set(messageErreurCampagne(e)),
    });
  }

  private appliquer(c: Campagne): void {
    this.campagne.set(c);
    this.annonceurId = c.annonceurId;
    this.titre = c.titre;
    this.dateDebut = c.dateDebut;
    this.dateFin = c.dateFin;
    this.creneaux = c.creneaux.map((x) => ({ ...x }));
    this.villesTexte = c.villes.join(', ');
    this.typeA = c.types.includes('A');
    this.typeB = c.types.includes('B');
    this.typeC = c.types.includes('C');
    this.porteursTexte = c.porteurs.join(', ');
    this.libererVisuel();
    if (c.avecVisuel) {
      this.api.visuel(c.id).subscribe({ next: (url) => this.visuelUrl.set(url), error: () => undefined });
    }
    this.resultats.set(null);
    if (c.statut !== 'BROUILLON') {
      this.api.resultats(c.id).subscribe({ next: (r) => this.resultats.set(r), error: () => undefined });
    }
  }

  private libererVisuel(): void {
    const url = this.visuelUrl();
    if (url) {
      URL.revokeObjectURL(url);
    }
    this.visuelUrl.set(null);
  }

  ajouterCreneau(): void {
    this.creneaux = [...this.creneaux, { debut: '08:00', fin: '10:00' }];
  }

  retirerCreneau(i: number): void {
    this.creneaux = this.creneaux.filter((_, j) => j !== i);
  }

  private liste(texte: string): string[] {
    return texte.split(/[,;\n]/).map((x) => x.trim()).filter((x) => x.length > 0);
  }

  demande(): DemandeCampagne {
    return {
      annonceurId: this.annonceurId ?? 0,
      titre: this.titre,
      dateDebut: this.dateDebut,
      dateFin: this.dateFin,
      creneaux: this.creneaux,
      villes: this.liste(this.villesTexte),
      types: [this.typeA ? 'A' : '', this.typeB ? 'B' : '', this.typeC ? 'C' : ''].filter((t) => t),
      porteurs: this.liste(this.porteursTexte),
    };
  }

  private action<T>(appel: Observable<T>, succes: string, suite: (resultat: T) => void): void {
    this.erreur.set(null);
    this.succes.set(null);
    this.conflits.set([]);
    this.occupe.set(true);
    appel.subscribe({
      next: (r) => {
        this.occupe.set(false);
        this.succes.set(succes);
        suite(r);
      },
      error: (e) => {
        this.occupe.set(false);
        this.erreur.set(messageErreurCampagne(e));
        this.conflits.set(conflitsDe(e));
      },
    });
  }

  /** Enregistre le brouillon (création ou modification). */
  enregistrer(): void {
    const c = this.campagne();
    if (c) {
      this.action(this.api.modifier(c.id, this.demande()), 'Brouillon enregistré.', (m) => this.appliquer(m));
    } else {
      this.action(this.api.creer(this.demande()), 'Brouillon créé : ajoutez maintenant le visuel.', (m) => {
        void this.router.navigate(['/campagnes', m.id]);
        this.appliquer(m);
      });
    }
  }

  televerser(evenement: Event): void {
    const entree = evenement.target as HTMLInputElement;
    const fichier = entree.files?.[0];
    const c = this.campagne();
    if (!fichier || !c) {
      return;
    }
    this.action(this.api.televerserVisuel(c.id, fichier), 'Visuel enregistré.', (m) => this.appliquer(m));
    entree.value = '';
  }

  /** Aperçu sans effet : écrans que la validation figerait et conflits éventuels. */
  verifier(): void {
    const c = this.campagne();
    if (!c) {
      this.erreur.set("Enregistrez d'abord le brouillon pour vérifier les conflits.");
      return;
    }
    const verifier = () => {
      this.action(this.api.verifier(c.id), '', (a) => {
        this.apercu.set(a);
        this.conflits.set(a.conflits);
        this.succes.set(a.conflits.length === 0 ? 'Aucun conflit : la campagne peut être validée.' : null);
      });
    };
    if (c.statut === 'BROUILLON' && this.modifiable()) {
      this.api.modifier(c.id, this.demande()).subscribe({
        next: (m) => {
          this.campagne.set(m);
          verifier();
        },
        error: (e) => this.erreur.set(messageErreurCampagne(e)),
      });
    } else {
      verifier();
    }
  }

  valider(): void {
    const c = this.campagne();
    if (!c) {
      return;
    }
    this.api.modifier(c.id, this.demande()).subscribe({
      next: () => this.action(this.api.valider(c.id), 'Campagne validée : les écrans sont figés.', (m) => this.appliquer(m)),
      error: (e) => this.erreur.set(messageErreurCampagne(e)),
    });
  }

  suspendre(): void {
    this.transition((id) => this.api.suspendre(id), 'Campagne suspendue : le contenu par défaut est rétabli.');
  }

  reprendre(): void {
    this.transition((id) => this.api.reprendre(id), 'Campagne reprise.');
  }

  repasserEnBrouillon(): void {
    this.transition((id) => this.api.repasserEnBrouillon(id), 'Campagne repassée en brouillon : la liste d\'écrans est libérée.');
  }

  prolonger(): void {
    this.transition((id) => this.api.prolonger(id, this.nouvelleFin), 'Date de fin prolongée.');
  }

  private transition(appel: (id: number) => Observable<Campagne>, succes: string): void {
    const c = this.campagne();
    if (c) {
      this.action(appel(c.id), succes, (m) => this.appliquer(m));
    }
  }

  supprimer(): void {
    const c = this.campagne();
    if (c) {
      this.action(this.api.supprimer(c.id), 'Brouillon supprimé.', () => void this.router.navigate(['/campagnes']));
    }
  }

  telechargerRapport(): void {
    const c = this.campagne();
    if (c) {
      this.action(this.api.telechargerRapport(c.id), 'Rapport annonceur téléchargé.', () => undefined);
    }
  }

  libelleType(t: string): string {
    return { A: 'A (écran 360°)', B: 'B (double écran)', C: 'C (écran simple)' }[t] ?? t;
  }

  causes(e: { heuresPerduesParCause: Record<string, number> }): string {
    const libelles: Record<string, string> = {
      HORS_LIGNE: 'hors ligne',
      ECRAN_ETEINT: 'écran éteint',
      PANNE: 'panne',
      MAINTENANCE: 'maintenance',
      CONTENU_NON_AFFICHE: 'contenu non affiché',
    };
    return Object.entries(e.heuresPerduesParCause)
      .filter(([, h]) => h > 0)
      .map(([cause, h]) => `${libelles[cause] ?? cause} ${h} h`)
      .join(', ');
  }
}
