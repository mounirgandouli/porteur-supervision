import { Component, computed, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { AuthService } from '../../core/auth/auth.service';
import { FormatExport, RapportsService } from '../../core/api/rapports.service';
import {
  COULEURS_SEVERITE,
  FiltresRapport,
  Indicateurs,
  LIBELLES_PERIODE,
  LIBELLES_PRIORITE_INCIDENT,
  LIBELLES_SEVERITE,
  PeriodeRapport,
  PrioriteIncident,
  Severite,
  TypePorteur,
  texteAutonomie,
} from '../../core/modeles';
import { GraphiqueBarresComponent } from '../../shared/graphique-barres.component';
import { GraphiqueCourbesComponent, Serie } from '../../shared/graphique-courbes.component';

const COULEURS = { service: '#34d399', reseau: '#60a5fa', ecrans: '#a78bfa', solaire: '#fbbf24', eolien: '#22d3ee', conso: '#fb923c' };

/** Date du jour au format AAAA-MM-JJ, dans le fuseau du navigateur. */
function aujourdhui(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/**
 * Tableau de bord de la Direction (BF10) : indicateurs du parc sur une période, filtrables par ville et type,
 * avec graphiques et exports PDF / Excel générés par le serveur. Un responsable de filiale ne reçoit que les sections
 * de sa filiale : la page affiche simplement celles présentes dans la réponse.
 */
@Component({
  selector: 'app-rapports',
  standalone: true,
  imports: [DatePipe, DecimalPipe, GraphiqueBarresComponent, GraphiqueCourbesComponent],
  templateUrl: './rapports.component.html',
  styleUrl: './rapports.component.css',
})
export class RapportsComponent {
  private readonly api = inject(RapportsService);
  readonly auth = inject(AuthService);

  readonly periodes: PeriodeRapport[] = ['AUJOURDHUI', 'SEPT_JOURS', 'TRENTE_JOURS', 'PERSONNALISEE'];
  readonly libellesPeriode = LIBELLES_PERIODE;
  readonly libellesSeverite = LIBELLES_SEVERITE;
  readonly couleurs = COULEURS;

  readonly filtres = signal<FiltresRapport>({ periode: 'SEPT_JOURS', debut: aujourdhui(), fin: aujourdhui(), ville: null, type: null });
  readonly indicateurs = signal<Indicateurs | null>(null);
  readonly chargement = signal(false);
  readonly exportEnCours = signal<FormatExport | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly message = signal<string | null>(null);

  readonly d = computed(() => this.indicateurs());
  readonly autonomie = texteAutonomie;
  /** Libellé d'une priorité d'incident (CRITIQUE -> Critique). */
  readonly libellePriorite = (code: string): string => LIBELLES_PRIORITE_INCIDENT[code as PrioriteIncident] ?? code;

  readonly dispoSeries = computed<{ categories: string[]; evolution: Serie[]; villes: string[]; parVille: Serie[] }>(() => {
    const dispo = this.d()?.disponibilite;
    if (!dispo) {
      return { categories: [], evolution: [], villes: [], parVille: [] };
    }
    const series = (lignes: typeof dispo.evolution): Serie[] => [
      { nom: 'EN_SERVICE', couleur: COULEURS.service, valeurs: lignes.map((l) => l.enService) },
      { nom: 'Réseau', couleur: COULEURS.reseau, valeurs: lignes.map((l) => l.reseau) },
      { nom: 'Écrans', couleur: COULEURS.ecrans, valeurs: lignes.map((l) => l.ecrans) },
    ].filter((s) => s.valeurs.some((v) => v !== null));
    return {
      categories: dispo.evolution.map((l) => l.libelle),
      evolution: series(dispo.evolution),
      villes: dispo.parVille.map((l) => l.libelle),
      parVille: series(dispo.parVille),
    };
  });

  readonly energieSeries = computed<{ categories: string[]; evolution: Serie[]; villes: string[]; parVille: Serie[] }>(() => {
    const e = this.d()?.energie;
    if (!e) {
      return { categories: [], evolution: [], villes: [], parVille: [] };
    }
    return {
      categories: e.evolution.map((p) => p.libelle),
      evolution: [
        { nom: 'Solaire', couleur: COULEURS.solaire, valeurs: e.evolution.map((p) => p.solaireKwh) },
        { nom: 'Éolien', couleur: COULEURS.eolien, valeurs: e.evolution.map((p) => p.eolienKwh) },
        { nom: 'Consommation', couleur: COULEURS.conso, valeurs: e.evolution.map((p) => p.consommationKwh) },
      ],
      villes: e.parVille.map((v) => v.ville),
      parVille: [
        { nom: 'Production', couleur: COULEURS.service, valeurs: e.parVille.map((v) => v.productionKwh) },
        { nom: 'Consommation', couleur: COULEURS.conso, valeurs: e.parVille.map((v) => v.consommationKwh) },
      ],
    };
  });

  readonly severites = computed(() => {
    const a = this.d()?.alertes;
    return a ? (Object.keys(a.parSeverite) as Severite[]) : [];
  });

  readonly filiales = computed(() => Object.entries(this.d()?.alertes?.parFiliale ?? {}));

  readonly alertesSeries = computed(() => {
    const a = this.d()?.alertes;
    return {
      categories: a?.evolution.map((p) => p.libelle) ?? [],
      evolution: a ? [{ nom: 'Alertes ouvertes', couleur: '#f87171', valeurs: a.evolution.map((p) => p.valeur) }] : [],
      severite: a ? this.severites().map((s) => ({ nom: LIBELLES_SEVERITE[s], couleur: COULEURS_SEVERITE[s], valeurs: [a.parSeverite[s]] })) : [],
    };
  });

  readonly audienceSeries = computed(() => {
    const a = this.d()?.audience;
    return {
      villes: a?.parVille.map((p) => p.libelle) ?? [],
      parVille: a ? [{ nom: 'Utilisateurs', couleur: COULEURS.reseau, valeurs: a.parVille.map((p) => p.valeur) }] : [],
      heures: a?.parHeure.map((p) => p.libelle) ?? [],
      parHeure: a ? [{ nom: 'Utilisateurs', couleur: COULEURS.ecrans, valeurs: a.parHeure.map((p) => p.valeur) }] : [],
    };
  });

  readonly libellesCommande: Partial<Record<string, string>> = {
    REDEMARRER_COEUR: 'Redémarrer un cœur', MODE_ECONOMIE: 'Mode économie', CHANGER_CONTENU_ECRAN: 'Changer le contenu écran',
  };

  constructor() {
    this.charger();
  }

  choisirPeriode(periode: PeriodeRapport): void {
    this.filtres.update((f) => ({ ...f, periode }));
    if (periode !== 'PERSONNALISEE') {
      this.charger();
    }
  }

  changer(champ: 'debut' | 'fin' | 'ville' | 'type', valeur: string): void {
    this.filtres.update((f) => ({ ...f, [champ]: champ === 'type' ? ((valeur || null) as TypePorteur | null) : valeur || null }));
    if (champ === 'ville' || champ === 'type') {
      this.charger();
    }
  }

  charger(): void {
    this.chargement.set(true);
    this.erreur.set(null);
    this.api.indicateurs(this.filtres()).subscribe({
      next: (d) => {
        this.indicateurs.set(d);
        this.chargement.set(false);
      },
      error: (e) => {
        this.chargement.set(false);
        this.erreur.set(e?.error?.detail ?? 'Indicateurs indisponibles (service Rapports injoignable ?).');
      },
    });
  }

  exporter(format: FormatExport): void {
    this.exportEnCours.set(format);
    this.message.set(null);
    this.erreur.set(null);
    this.api.exporter(format, this.filtres()).subscribe({
      next: (nom) => {
        this.exportEnCours.set(null);
        this.message.set(`Rapport ${format === 'pdf' ? 'PDF' : 'Excel'} enregistré : ${nom}`);
      },
      error: () => {
        this.exportEnCours.set(null);
        this.erreur.set("L'export a échoué : réessayez dans un instant.");
      },
    });
  }

  voit(section: string): boolean {
    return (this.d()?.sections as string[] | undefined)?.includes(section) ?? false;
  }
}
