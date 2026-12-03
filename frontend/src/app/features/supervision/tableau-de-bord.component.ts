import { Component, computed, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { EMPTY, catchError, forkJoin, of, startWith, switchMap, timer } from 'rxjs';
import { CarteComponent, PointCarte } from '../../shared/carte.component';
import { DetailPorteurComponent } from './detail-porteur.component';
import { AuthService } from '../../core/auth/auth.service';
import { PanneauAlertesComponent } from '../alertes/panneau-alertes.component';
import { PorteursARisqueComponent } from '../ia/porteurs-a-risque.component';
import {
  COULEURS_STATUT_AFFICHE,
  DUREES_DEMO_ENVOIS,
  LIBELLES_STATUT_AFFICHE,
  Mesure,
  DemandePannesGroupe,
  PanneSimulee,
  Porteur,
  ResultatPannesGroupe,
  SeveritePanne,
  Statistiques,
  StatutAffiche,
  accorder,
  formaterDureeDemo,
  statutAffiche,
  VILLES,
} from '../../core/modeles';
import { SupervisionService } from '../../core/api/supervision.service';

type Filtre = 'TOUS' | StatutAffiche;

const PERIODE_RAFRAICHISSEMENT_MS = 3000;

/** Page de supervision : indicateurs, carte et état technique des Porteurs en service. */
@Component({
  selector: 'app-tableau-de-bord',
  standalone: true,
  imports: [CarteComponent, DetailPorteurComponent, PanneauAlertesComponent, PorteursARisqueComponent, DatePipe, DecimalPipe],
  templateUrl: './tableau-de-bord.component.html',
  styleUrl: './tableau-de-bord.component.css',
})
export class TableauDeBordComponent {
  /** Le panneau des alertes n'est pas affiché à un profil sans accès aux alertes (technicien). */
  readonly auth = inject(AuthService);
  private readonly api = inject(SupervisionService);

  readonly porteurs = signal<Porteur[]>([]);
  readonly stats = signal<Statistiques | null>(null);
  readonly mesures = signal<Mesure[]>([]);
  readonly selectionCode = signal<string | null>(null);
  readonly filtre = signal<Filtre>('TOUS');
  readonly erreur = signal<string | null>(null);
  readonly derniereMaj = signal<Date | null>(null);
  readonly villesDemo = VILLES.map((v) => v.nom);
  readonly porteeDemo = signal<'PARC' | 'VILLE' | 'TYPE'>('PARC');
  readonly villeDemo = signal(this.villesDemo[0]);
  readonly typeDemo = signal<'A' | 'B' | 'C' | 'D'>('A');
  readonly severiteDemo = signal<SeveritePanne>('CRITIQUE');
  readonly dureeDemo = signal(20);
  /** Période réelle d'un envoi du simulateur, lue de la configuration (5 s par défaut). */
  readonly periodeEnvoiS = signal(5);
  readonly dureesDemo = DUREES_DEMO_ENVOIS;
  readonly pannesGlobales = signal<PanneSimulee[]>(['BATTERIE']);
  readonly actionDemoEnCours = signal(false);
  readonly retourActionDemo = signal<{ texte: string; erreur: boolean } | null>(null);
  readonly choixPannes: { code: PanneSimulee; libelle: string }[] = [
    { code: 'BATTERIE', libelle: 'Panne batterie' }, { code: 'DEGRADATION_BATTERIE', libelle: 'Dégradation lente batterie' },
    { code: 'ECRAN', libelle: 'Écran éteint' }, { code: 'RESEAU', libelle: 'Débit faible ou hors ligne' },
    { code: 'CAPTEURS_METEO', libelle: 'Capteurs météo' },
    { code: 'ECHEC_COMMANDE', libelle: 'Échec de la prochaine commande' },
  ];

  readonly accorder = accorder;
  readonly libelles = LIBELLES_STATUT_AFFICHE;
  readonly couleurs = COULEURS_STATUT_AFFICHE;
  readonly statuts: StatutAffiche[] = ['EN_SERVICE', 'DEGRADE', 'HORS_LIGNE', 'EN_MAINTENANCE'];
  readonly statutAffiche = statutAffiche;

  readonly selection = computed(() => this.porteurs().find((p) => p.code === this.selectionCode()) ?? null);

  readonly points = computed<PointCarte[]>(() =>
    this.porteurs().map((p) => {
      const statut = statutAffiche(p);
      return {
        code: p.code,
        latitude: p.latitude,
        longitude: p.longitude,
        couleur: COULEURS_STATUT_AFFICHE[statut],
        infobulle: `<strong>${p.code}</strong><br>${p.ville} · ${LIBELLES_STATUT_AFFICHE[statut]}`
          + `<br>Batterie ${Math.round(p.batteriePct)} %`
          + (p.pannesSimulees?.length ? `<br><strong>Panne simulée : ${p.pannesSimulees.join(', ')}</strong>` : ''),
      };
    }),
  );

  readonly porteursFiltres = computed(() => {
    const f = this.filtre();
    const liste = f === 'TOUS' ? this.porteurs() : this.porteurs().filter((p) => statutAffiche(p) === f);
    // Les Porteurs à problème d'abord, ceux en maintenance à la fin, puis par code.
    const ordre: Record<StatutAffiche, number> = { HORS_LIGNE: 0, DEGRADE: 1, EN_SERVICE: 2, EN_MAINTENANCE: 3 };
    return [...liste].sort(
      (a, b) => ordre[statutAffiche(a)] - ordre[statutAffiche(b)] || a.code.localeCompare(b.code),
    );
  });

  readonly filtres = computed(() => {
    const s = this.stats();
    return [
      { valeur: 'TOUS' as Filtre, libelle: 'Tous', nombre: s?.total ?? 0 },
      { valeur: 'EN_SERVICE' as Filtre, libelle: 'En service', nombre: s?.enService ?? 0 },
      { valeur: 'DEGRADE' as Filtre, libelle: 'Dégradés', nombre: s?.degrades ?? 0 },
      { valeur: 'HORS_LIGNE' as Filtre, libelle: 'Hors ligne', nombre: s?.horsLigne ?? 0 },
      { valeur: 'EN_MAINTENANCE' as Filtre, libelle: 'En maintenance', nombre: s?.enMaintenance ?? 0 },
    ];
  });

  readonly bilanEnergie = computed(() => {
    const s = this.stats();
    return s ? s.productionTotaleW - s.consommationTotaleW : 0;
  });

  libelleDuree(envois: number): string {
    return formaterDureeDemo(envois, this.periodeEnvoiS());
  }

  constructor() {
    if (this.auth.permissions().forcerPannes) {
      this.api.configurationDemo().pipe(catchError(() => EMPTY), takeUntilDestroyed())
        .subscribe((c) => this.periodeEnvoiS.set(c.periodeEnvoiSecondes));
    }
    // Rafraîchissement du parc toutes les 3 s.
    // Prévu au sprint « Alertes » : passage en WebSocket pour un vrai temps réel.
    timer(0, PERIODE_RAFRAICHISSEMENT_MS)
      .pipe(
        switchMap(() =>
          forkJoin({ porteurs: this.api.porteurs(), stats: this.api.statistiques() }).pipe(
            catchError(() => {
              this.erreur.set("Le service Télémétrie ne répond pas (port 8081). Nouvel essai dans quelques secondes…");
              return EMPTY;
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe(({ porteurs, stats }) => {
        this.porteurs.set(porteurs);
        this.stats.set(stats);
        this.erreur.set(null);
        this.derniereMaj.set(new Date());
      });

    // Historique du Porteur sélectionné.
    toObservable(this.selectionCode)
      .pipe(
        switchMap((code) =>
          code
            ? timer(0, PERIODE_RAFRAICHISSEMENT_MS).pipe(
                switchMap(() => this.api.mesures(code, 60).pipe(catchError(() => EMPTY))),
                startWith([] as Mesure[]),
              )
            : of([] as Mesure[]),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((m) => this.mesures.set(m));
  }

  choisir(code: string): void {
    this.selectionCode.set(this.selectionCode() === code ? null : code);
  }

  /** Depuis une alerte : ouvre la fiche du Porteur (sans la refermer s'il était déjà sélectionné). */
  voirPorteur(code: string): void {
    this.selectionCode.set(code);
  }

  fermerDetail(): void {
    this.selectionCode.set(null);
  }

  basculerPanneGlobale(panne: PanneSimulee, actif: boolean): void {
    this.pannesGlobales.update((liste) => actif ? [...new Set([...liste, panne])] : liste.filter((p) => p !== panne));
  }

  lancerActionGroupe(restaurer = false): void {
    const pannes = restaurer ? ['AUCUNE' as PanneSimulee] : this.pannesGlobales();
    if (!pannes.length) {
      this.retourActionDemo.set({ texte: 'Sélectionnez au moins un type de panne.', erreur: true });
      return;
    }
    const demande: DemandePannesGroupe = {
      portee: this.porteeDemo(), pannes, dureeTicks: this.dureeDemo(), severite: this.severiteDemo(),
      ...(this.porteeDemo() === 'VILLE' ? { ville: this.villeDemo() } : {}),
      ...(this.porteeDemo() === 'TYPE' ? { type: this.typeDemo() } : {}),
    };
    this.actionDemoEnCours.set(true);
    this.retourActionDemo.set(null);
    this.api.forcerPannesGroupe(demande).subscribe({
      next: (r: ResultatPannesGroupe) => {
        this.actionDemoEnCours.set(false);
        this.retourActionDemo.set({
          texte: restaurer
            ? `Restauration envoyée à ${r.commandesEnvoyees} Porteur(s) de ${r.filtre}.`
            : `${r.commandesEnvoyees} panne(s) envoyée(s) à ${r.filtre} (${this.severiteDemo().toLowerCase()}, ${this.libelleDuree(this.dureeDemo())}). ${r.porteursIgnoresSansEcran} Porteur(s) sans écran ignoré(s).`,
          erreur: false,
        });
      },
      error: (e) => {
        this.actionDemoEnCours.set(false);
        this.retourActionDemo.set({ texte: e?.error?.detail ?? 'Action globale impossible.', erreur: true });
      },
    });
  }
}
