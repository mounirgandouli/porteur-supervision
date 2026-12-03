import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ESPACES_FILIALES } from '../../core/auth/permissions';
import { EspacesService } from '../../core/api/espaces.service';
import { InterventionsService } from '../../core/api/interventions.service';
import { FormatExport } from '../../core/api/rapports.service';
import {
  COULEURS_ETAT_ESPACE,
  ChiffreCle,
  Espace,
  EtatEspace,
  Intervention,
  LIBELLES_ETAT_ESPACE,
  LIBELLES_PERIODE,
  LIBELLES_STATUT_INTERVENTION,
  PeriodeRapport,
} from '../../core/modeles';
import { CarteComponent, PointCarte } from '../../shared/carte.component';
import { GraphiqueBarresComponent } from '../../shared/graphique-barres.component';
import { GraphiqueCourbesComponent, Serie } from '../../shared/graphique-courbes.component';
import { PanneauAlertesComponent } from '../alertes/panneau-alertes.component';

/** Rafraîchissement de l'espace (état des Porteurs, phrases). */
const RAFRAICHISSEMENT_MS = 60_000;
const PALETTE = ['#60a5fa', '#fb923c', '#34d399', '#a78bfa', '#22d3ee'];

/** Bonne, mauvaise ou neutre : couleur de la flèche d'un chiffre clé. */
export function appreciation(c: ChiffreCle): 'bonne' | 'mauvaise' | 'neutre' {
  if (c.sens === 'NEUTRE' || (c.tendance !== 'HAUSSE' && c.tendance !== 'BAISSE')) {
    return 'neutre';
  }
  return c.tendance === c.sens ? 'bonne' : 'mauvaise';
}

/**
 * Espace d'une filiale (page d'accueil d'un responsable) : synthèse en phrases simples, chiffres clés comparés à la
 * période précédente et à l'objectif, carte et Porteurs vus sous l'angle du métier, alertes, interventions,
 * graphiques, incidents et détails repliables. Tout le contenu vient du service Rapports (générique pour les
 * six espaces) ; ADMIN et DIRECTION choisissent la filiale.
 */
@Component({
  selector: 'app-espace',
  standalone: true,
  imports: [DatePipe, RouterLink, CarteComponent, GraphiqueBarresComponent, GraphiqueCourbesComponent, PanneauAlertesComponent],
  templateUrl: './espace.component.html',
  styleUrl: './espace.component.css',
})
export class EspaceComponent {
  private readonly api = inject(EspacesService);
  private readonly interventionsApi = inject(InterventionsService);
  private readonly router = inject(Router);
  readonly auth = inject(AuthService);

  readonly periodes: PeriodeRapport[] = ['AUJOURDHUI', 'SEPT_JOURS', 'TRENTE_JOURS'];
  readonly libellesPeriode = LIBELLES_PERIODE;
  readonly libellesEtat = LIBELLES_ETAT_ESPACE;
  readonly etats: EtatEspace[] = ['OK', 'ATTENTION', 'PROBLEME', 'INACTIF'];
  readonly couleursEtat = COULEURS_ETAT_ESPACE;
  readonly libellesStatut = LIBELLES_STATUT_INTERVENTION;
  readonly filiales = Object.keys(ESPACES_FILIALES);
  readonly titresFiliales = ESPACES_FILIALES;
  readonly appreciation = appreciation;

  /** Un responsable voit sa filiale (null : le serveur la lit dans le jeton) ; ADMIN et DIRECTION choisissent. */
  readonly choixFiliale = !this.auth.utilisateur()?.filiale;
  readonly filiale = signal<string | null>(null);
  readonly periode = signal<PeriodeRapport>('SEPT_JOURS');
  readonly espace = signal<Espace | null>(null);
  readonly interventions = signal<Intervention[]>([]);
  readonly chargement = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly exportEnCours = signal<FormatExport | null>(null);
  readonly message = signal<string | null>(null);

  readonly points = computed<PointCarte[]>(() =>
    (this.espace()?.carte ?? []).map((p) => ({
      code: p.code,
      latitude: p.latitude,
      longitude: p.longitude,
      couleur: COULEURS_ETAT_ESPACE[p.etat],
      infobulle: `${p.code}${p.ville ? ' · ' + p.ville : ''} — ${p.libelle}`,
      attenue: p.etat === 'INACTIF',
    })),
  );

  readonly graphiques = computed(() =>
    (this.espace()?.graphiques ?? []).map((g) => ({
      ...g,
      seriesCouleur: g.series.map<Serie>((s, i) => ({ nom: s.nom, couleur: PALETTE[i % PALETTE.length], valeurs: s.valeurs })),
    })),
  );

  /** Interventions ouvertes d'abord, puis les plus récentes (le serveur ne renvoie que celles de la filiale). */
  readonly interventionsAffichees = computed(() => {
    const ouvertes = (i: Intervention) => (i.statut === 'PLANIFIEE' || i.statut === 'EN_COURS' ? 0 : 1);
    return [...this.interventions()].sort((a, b) => ouvertes(a) - ouvertes(b) || b.creeLe.localeCompare(a.creeLe)).slice(0, 8);
  });

  /** L'espace TDC n'a pas d'alertes (sa filiale n'en reçoit aucune). */
  readonly avecAlertes = computed(() => this.auth.permissions().lireAlertes && this.espace()?.espace !== 'DONNEES');

  readonly selection = signal<string | null>(null);

  constructor() {
    const parametre = inject(ActivatedRoute).snapshot.queryParamMap.get('filiale');
    if (this.choixFiliale) {
      this.filiale.set(parametre && ESPACES_FILIALES[parametre] ? parametre : 'TPUB');
    }
    this.charger();
    const minuteur = setInterval(() => this.charger(false), RAFRAICHISSEMENT_MS);
    inject(DestroyRef).onDestroy(() => clearInterval(minuteur));
  }

  charger(afficherChargement = true): void {
    if (afficherChargement) {
      this.chargement.set(true);
    }
    this.api.espace({ periode: this.periode() }, this.filiale()).subscribe({
      next: (e) => {
        this.espace.set(e);
        this.erreur.set(null);
        this.chargement.set(false);
      },
      error: () => {
        this.erreur.set('Votre espace est momentanément indisponible. Nouvel essai dans une minute.');
        this.chargement.set(false);
      },
    });
    if (this.auth.permissions().lireInterventions) {
      this.interventionsApi.lister().subscribe({
        next: (liste) => this.interventions.set(liste),
        error: () => this.interventions.set([]),
      });
    }
  }

  changerPeriode(p: PeriodeRapport): void {
    this.periode.set(p);
    this.charger();
  }

  changerFiliale(f: string): void {
    this.filiale.set(f);
    this.router.navigate([], { queryParams: { filiale: f }, replaceUrl: true });
    this.charger();
  }

  exporter(format: FormatExport): void {
    this.exportEnCours.set(format);
    this.message.set(null);
    this.api.exporter(format, { periode: this.periode() }, this.filiale()).subscribe({
      next: (nom) => {
        this.message.set(`Rapport « ${nom} » téléchargé.`);
        this.exportEnCours.set(null);
      },
      error: () => {
        this.message.set('Le rapport n\'a pas pu être généré. Réessayez dans un instant.');
        this.exportEnCours.set(null);
      },
    });
  }

  fleche(c: ChiffreCle): string {
    return c.tendance === 'HAUSSE' ? '▲' : c.tendance === 'BAISSE' ? '▼' : c.tendance === 'STABLE' ? '=' : '';
  }

  /** « 95 % la période précédente » (rien pour un état instantané). */
  precedent(c: ChiffreCle): string | null {
    if (c.precedent === null) {
      return null;
    }
    const v = Number.isInteger(c.precedent) ? String(c.precedent) : c.precedent.toFixed(1).replace('.', ',');
    return `${v}${c.unite ? ' ' + c.unite : ''} la période précédente`;
  }

  voirPorteur(code: string): void {
    this.selection.set(code);
    document.getElementById('porteur-' + code)?.scrollIntoView({ behavior: 'smooth', block: 'center' });
  }
}
