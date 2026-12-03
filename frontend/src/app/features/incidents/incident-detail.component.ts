import { Component, DestroyRef, computed, effect, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { timer } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import {
  COULEURS_PRIORITE_INCIDENT,
  COULEURS_SEVERITE,
  Incident,
  LIBELLES_ESCALADE,
  LIBELLES_PRIORITE_INCIDENT,
  LIBELLES_SEVERITE,
  LIBELLES_STATUT_INCIDENT,
  compteurSla,
  depuisIncident,
  depuisIncidentPreventif,
} from '../../core/modeles';
import { AssistantIaComponent } from '../ia/assistant-ia.component';
import { IncidentsService, messageErreurIncident } from '../../core/api/incidents.service';

/** Rafraîchissement de sécurité de la fiche (en plus des messages temps réel). */
const RAFRAICHISSEMENT_MS = 30000;
const LONGUEUR_MIN_COMMENTAIRE = 10;

/**
 * Fiche d'un incident (BF11) : compteurs SLA en temps réel, alertes regroupées (les alertes préventives de l'IA sont
 * signalées), interventions liées, chronologie. ADMIN et OPERATEUR acquittent, créent une intervention, résolvent
 * (la résolution est proposée quand les alertes sont résolues et l'intervention terminée) et ajoutent des notes.
 */
@Component({
  selector: 'app-incident-detail',
  standalone: true,
  imports: [DatePipe, RouterLink, AssistantIaComponent],
  templateUrl: './incident-detail.component.html',
  styleUrl: './incidents.component.css',
})
export class IncidentDetailComponent {
  private readonly api = inject(IncidentsService);
  private readonly id = Number(inject(ActivatedRoute).snapshot.paramMap.get('id'));
  readonly auth = inject(AuthService);

  readonly incident = signal<Incident | null>(null);
  readonly introuvable = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly resolutionOuverte = signal(false);
  readonly commentaireResolution = signal('');
  readonly note = signal('');

  readonly libellesStatut = LIBELLES_STATUT_INCIDENT;
  readonly libellesPriorite = LIBELLES_PRIORITE_INCIDENT;
  readonly couleursPriorite = COULEURS_PRIORITE_INCIDENT;
  readonly libellesEscalade = LIBELLES_ESCALADE;
  readonly libellesSeverite = LIBELLES_SEVERITE;
  readonly couleursSeverite = COULEURS_SEVERITE;

  readonly peutGerer = computed(() => this.auth.permissions().gererIncidents);
  readonly actif = computed(() => ['OUVERT', 'ACQUITTE', 'EN_INTERVENTION'].includes(this.incident()?.statut ?? ''));
  readonly peutAcquitter = computed(() => this.peutGerer() && this.incident()?.statut === 'OUVERT');
  readonly peutResoudre = computed(() => this.peutGerer() && (['ACQUITTE', 'EN_INTERVENTION'].includes(this.incident()?.statut ?? '')
      || (this.incident()?.statut === 'OUVERT' && !!this.incident()?.resolutionProposee)));
  readonly peutCreerIntervention = computed(() => this.peutGerer() && this.actif());
  readonly commentaireValide = computed(() => this.commentaireResolution().trim().length >= LONGUEUR_MIN_COMMENTAIRE);
  readonly preRemplissage = computed(() => {
    const i = this.incident();
    return i ? depuisIncident(i) : {};
  });
  /** Paramètres d'URL de la page Interventions (formulaire pré-rempli). */
  readonly parametresIntervention = computed(() => this.versParametres(this.preRemplissage()));
  /** Incident issu d'une prédiction (alertes actives toutes préventives) : contrôle préventif pré-rempli, sinon null. */
  readonly parametresPreventif = computed(() => {
    const i = this.incident();
    const pre = i ? depuisIncidentPreventif(i) : null;
    return pre ? this.versParametres(pre) : null;
  });

  private versParametres(pre: object): Record<string, unknown> {
    return Object.fromEntries(Object.entries(pre).filter(([, v]) => v !== undefined && v !== null));
  }

  constructor() {
    this.charger();
    timer(RAFRAICHISSEMENT_MS, RAFRAICHISSEMENT_MS).pipe(takeUntilDestroyed(inject(DestroyRef))).subscribe(() => this.charger());
    // Les messages temps réel (acquittement par un collègue, nouvelle alerte, escalade) mettent la fiche à jour.
    effect(() => {
      const maj = this.api.actifs().find((i) => i.id === this.id);
      if (maj) {
        this.incident.set(maj);
      }
    }, { allowSignalWrites: true });
  }

  charger(): void {
    this.api.detail(this.id).subscribe({
      next: (i) => {
        this.incident.set(i);
        this.introuvable.set(false);
      },
      error: (e) => {
        if (e?.status === 404) {
          this.introuvable.set(true);
        } else {
          this.erreur.set(messageErreurIncident(e));
        }
      },
    });
  }

  acquittement() {
    const i = this.incident();
    return i ? compteurSla(this.api.restantAcquittementS(i)) : null;
  }

  resolution() {
    const i = this.incident();
    return i ? compteurSla(this.api.restantResolutionS(i)) : null;
  }

  acquitter(): void {
    this.agir(this.api.acquitter(this.id), 'Incident acquitté.');
  }

  resoudre(): void {
    if (!this.commentaireValide()) {
      this.erreur.set(`Le commentaire de résolution doit comporter au moins ${LONGUEUR_MIN_COMMENTAIRE} caractères.`);
      return;
    }
    this.agir(this.api.resoudre(this.id, this.commentaireResolution().trim()), 'Incident résolu.', () => {
      this.resolutionOuverte.set(false);
      this.commentaireResolution.set('');
    });
  }

  commenter(): void {
    const texte = this.note().trim();
    if (!texte) {
      return;
    }
    this.agir(this.api.commenter(this.id, texte), 'Note ajoutée.', () => this.note.set(''));
  }

  private agir(appel: ReturnType<IncidentsService['acquitter']>, message: string, apres: () => void = () => undefined): void {
    this.enCours.set(true);
    this.erreur.set(null);
    this.succes.set(null);
    appel.subscribe({
      next: (i) => {
        this.incident.set(i);
        this.succes.set(message);
        this.enCours.set(false);
        apres();
      },
      error: (e) => {
        this.erreur.set(messageErreurIncident(e));
        this.enCours.set(false);
      },
    });
  }
}
