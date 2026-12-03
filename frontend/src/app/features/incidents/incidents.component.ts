import { Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import {
  COULEURS_PRIORITE_INCIDENT,
  Incident,
  LIBELLES_ESCALADE,
  LIBELLES_PRIORITE_INCIDENT,
  LIBELLES_STATUT_INCIDENT,
  PRIORITES_INCIDENT,
  PrioriteIncident,
  STATUTS_INCIDENT,
  SlaPriorite,
  StatutIncident,
  SyntheseIncidents,
  compteurSla,
} from '../../core/modeles';
import { IncidentsService, messageErreurIncident, trierParUrgence } from '../../core/api/incidents.service';

/**
 * Incidents (BF11) : liste filtrable des incidents du périmètre de l'utilisateur avec, pour chacun, le compteur SLA
 * (acquittement et résolution) qui décompte en temps réel. L'administrateur règle ici les délais par priorité.
 * Un technicien ne voit que les incidents liés à ses interventions (« Mes incidents »).
 */
@Component({
  selector: 'app-incidents',
  standalone: true,
  imports: [DatePipe, RouterLink],
  templateUrl: './incidents.component.html',
  styleUrl: './incidents.component.css',
})
export class IncidentsComponent {
  private readonly api = inject(IncidentsService);
  readonly auth = inject(AuthService);

  readonly incidents = signal<Incident[]>([]);
  readonly synthese = signal<SyntheseIncidents | null>(null);
  readonly charge = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly filtreStatut = signal<StatutIncident | null>(null);
  readonly filtrePriorite = signal<PrioriteIncident | null>(null);
  readonly filtrePorteur = signal('');
  readonly actifsSeulement = signal(true);
  readonly slaOuvert = signal(false);
  readonly delais = signal<SlaPriorite[]>([]);
  /** Valeurs en cours de saisie, par priorité. */
  readonly saisie = signal<Record<string, { ack: number; res: number }>>({});

  readonly statuts = STATUTS_INCIDENT;
  readonly priorites = PRIORITES_INCIDENT;
  readonly libellesStatut = LIBELLES_STATUT_INCIDENT;
  readonly libellesPriorite = LIBELLES_PRIORITE_INCIDENT;
  readonly couleursPriorite = COULEURS_PRIORITE_INCIDENT;
  readonly libellesEscalade = LIBELLES_ESCALADE;

  readonly titre = computed(() => (this.auth.permissions().gererIncidents || this.auth.permissions().lireSla ? 'Incidents' : 'Mes incidents'));
  readonly peutRegler = computed(() => this.auth.permissions().reglerSla);
  readonly peutLireSla = computed(() => this.auth.permissions().lireSla);
  readonly peutGerer = computed(() => this.auth.permissions().gererIncidents);

  // Résolution groupée (ADMIN, OPERATEUR)
  readonly groupeOuvert = signal(false);
  readonly nombreResolvables = signal<number | null>(null);
  readonly commentaireGroupe = signal('');
  readonly commentaireGroupeValide = computed(() => this.commentaireGroupe().trim().length >= 10);

  constructor() {
    this.charger();
    if (this.peutLireSla()) {
      this.api.delaisSla().subscribe({ next: (d) => this.recevoirDelais(d), error: () => this.delais.set([]) });
    }
  }

  /** Incidents affichés : les mises à jour du temps réel remplacent les lignes de la liste chargée. */
  readonly affiches = computed(() => {
    const direct = new Map(this.api.actifs().map((i) => [i.id, i]));
    return this.incidents().map((i) => direct.get(i.id) ?? i);
  });

  charger(): void {
    this.charge.set(false);
    this.api.lister({
      statut: this.filtreStatut(), priorite: this.filtrePriorite(), porteur: this.filtrePorteur().trim().toUpperCase() || null,
      actifs: this.actifsSeulement() && !this.filtreStatut(),
    }).subscribe({
      next: (liste) => {
        this.incidents.set(this.filtreStatut() || !this.actifsSeulement() ? liste : trierParUrgence(liste));
        this.charge.set(true);
        this.erreur.set(null);
      },
      error: (e) => {
        this.erreur.set(messageErreurIncident(e));
        this.charge.set(true);
      },
    });
    this.api.synthese().subscribe({ next: (s) => this.synthese.set(s), error: () => this.synthese.set(null) });
  }

  filtrer(filtre: 'statut' | 'priorite', valeur: string): void {
    if (filtre === 'statut') this.filtreStatut.set((valeur || null) as StatutIncident | null);
    if (filtre === 'priorite') this.filtrePriorite.set((valeur || null) as PrioriteIncident | null);
    this.charger();
  }

  filtrerPorteur(valeur: string): void {
    this.filtrePorteur.set(valeur);
    this.charger();
  }

  basculerActifs(coche: boolean): void {
    this.actifsSeulement.set(coche);
    this.charger();
  }

  /** Compteur d'acquittement : null si déjà acquitté. */
  acquittement(i: Incident) {
    return compteurSla(this.api.restantAcquittementS(i));
  }

  resolution(i: Incident) {
    return compteurSla(this.api.restantResolutionS(i));
  }

  // ------------------------------------------------------------------ délais SLA (ADMIN)

  private recevoirDelais(d: SlaPriorite[]): void {
    this.delais.set(d);
    this.saisie.set(Object.fromEntries(d.map((s) => [s.priorite, { ack: s.acquittementMinutes, res: s.resolutionMinutes }])));
  }

  saisir(priorite: PrioriteIncident, champ: 'ack' | 'res', valeur: string): void {
    const courant = this.saisie()[priorite] ?? { ack: 0, res: 0 };
    this.saisie.set({ ...this.saisie(), [priorite]: { ...courant, [champ]: Number(valeur) } });
  }

  enregistrerSla(priorite: PrioriteIncident): void {
    const v = this.saisie()[priorite];
    if (!v || !(v.ack >= 1) || !(v.res > v.ack)) {
      this.erreur.set('Le délai d’acquittement doit être d’au moins une minute et inférieur au délai de résolution.');
      return;
    }
    this.erreur.set(null);
    this.api.modifierSla(priorite, v.ack, v.res).subscribe({
      next: (d) => {
        this.recevoirDelais(d);
        this.succes.set(`Délais de la priorité ${LIBELLES_PRIORITE_INCIDENT[priorite]} enregistrés : ils s’appliquent aux incidents ouverts à partir de maintenant.`);
      },
      error: (e) => this.erreur.set(messageErreurIncident(e)),
    });
  }

  // ------------------------------------------------------------------ résolution groupée

  /** Ouvre le panneau et compte les incidents concernés (affiché dans la confirmation). */
  ouvrirResolutionGroupee(): void {
    this.groupeOuvert.set(!this.groupeOuvert());
    if (!this.groupeOuvert()) return;
    this.nombreResolvables.set(null);
    this.api.resolvables().subscribe({
      next: (r) => this.nombreResolvables.set(r.nombre),
      error: (e) => this.erreur.set(messageErreurIncident(e)),
    });
  }

  confirmerResolutionGroupee(): void {
    const n = this.nombreResolvables();
    if (!n || !this.commentaireGroupeValide()) return;
    this.api.resoudreGroupe(this.commentaireGroupe().trim()).subscribe({
      next: (r) => {
        this.succes.set(`${r.resolus} incident(s) résolu(s).`);
        this.erreur.set(null);
        this.groupeOuvert.set(false);
        this.commentaireGroupe.set('');
        this.charger();
      },
      error: (e) => this.erreur.set(messageErreurIncident(e)),
    });
  }
}
