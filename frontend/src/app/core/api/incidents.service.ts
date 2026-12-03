import { Injectable, computed, inject, signal } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Observable, tap } from 'rxjs';
import { Client } from '@stomp/stompjs';
import { AuthService } from '../auth/auth.service';
import { Incident, MessageIncident, NiveauEscalade, PrioriteIncident, SlaPriorite, StatutIncident, SyntheseIncidents } from '../modeles';

/** Durée d'affichage d'une notification d'escalade. */
const DUREE_NOTIFICATION_MS = 20000;
const NOTIFICATIONS_MAX = 4;

export interface FiltresIncidents {
  statut?: StatutIncident | null;
  priorite?: PrioriteIncident | null;
  porteur?: string | null;
  actifs?: boolean;
}

/** Notification à l'écran : un rappel ou une escalade reçu(e) en temps réel. */
export interface NotificationIncident {
  id: number;
  niveau: NiveauEscalade;
  message: string;
  incidentId: number;
  numero: string;
}

/** Message d'erreur lisible pour l'utilisateur (champ « detail » du ProblemDetail du serveur). */
export function messageErreurIncident(e: unknown): string {
  if (e instanceof HttpErrorResponse) {
    if (e.error?.detail) {
      return e.error.detail;
    }
    if (e.status === 0 || e.status === 502 || e.status === 503) {
      return 'Service Incidents injoignable, réessayez dans un instant.';
    }
    if (e.status === 403) {
      return "Vous n'avez pas le droit d'effectuer cette action.";
    }
    if (e.status === 404) {
      return 'Incident introuvable.';
    }
  }
  return 'Action impossible pour le moment.';
}

/**
 * Accès au service Incidents (BF11) : API REST (/api/incidents via la gateway) et temps réel par WebSocket STOMP
 * (/ws/incidents?access_token=..., abonnement à /user/queue/incidents : le serveur n'y envoie que les incidents du
 * périmètre de l'utilisateur, et les rappels ou escalades qui le concernent). Tient la liste des incidents actifs et
 * une horloge d'une seconde qui fait décompter les délais SLA entre deux messages du serveur.
 */
@Injectable({ providedIn: 'root' })
export class IncidentsService {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private client?: Client;
  private minuteurHorloge?: ReturnType<typeof setInterval>;
  private readonly minuteursFermeture = new Map<number, ReturnType<typeof setTimeout>>();
  private prochainId = 1;
  /** Écart (ms) entre l'horloge du serveur et celle du navigateur, relevé à chaque réponse. */
  private decalageMs = 0;

  /** Incidents actifs (Ouvert, Acquitté, En intervention), les plus urgents d'abord. */
  readonly actifs = signal<Incident[]>([]);
  readonly notifications = signal<NotificationIncident[]>([]);
  readonly connecte = signal(false);
  readonly probleme = signal<string | null>(null);
  /** Instant courant du navigateur, rafraîchi chaque seconde (les compteurs en dépendent). */
  readonly maintenant = signal(Date.now());

  /** Compteur de l'en-tête : incidents que personne n'a encore acquittés. */
  readonly nonAcquittes = computed(() => this.actifs().filter((i) => i.statut === 'OUVERT').length);
  readonly critiqueNonAcquitte = computed(() => this.actifs().some((i) => i.statut === 'OUVERT' && i.priorite === 'CRITIQUE'));

  /** Démarre le temps réel (une seule fois) : horloge, connexion STOMP avec reconnexion automatique, chargement initial. */
  demarrer(): void {
    if (this.client) {
      return;
    }
    this.minuteurHorloge = setInterval(() => this.maintenant.set(Date.now()), 1000);
    const protocole = location.protocol === 'https:' ? 'wss' : 'ws';
    this.client = new Client({
      reconnectDelay: 5000,
      heartbeatIncoming: 10000,
      heartbeatOutgoing: 10000,
      beforeConnect: async () => {
        try {
          const jeton = await this.auth.jetonValide();
          this.client!.brokerURL = `${protocole}://${location.host}/ws/incidents?access_token=${encodeURIComponent(jeton)}`;
        } catch {
          this.signaler('session expirée, reconnectez-vous');
        }
      },
      onConnect: () => {
        this.connecte.set(true);
        this.probleme.set(null);
        this.client!.subscribe('/user/queue/incidents', (message) => this.traiterMessage(JSON.parse(message.body)));
        this.recharger();
      },
      onWebSocketClose: (e: CloseEvent) =>
        this.signaler(e?.code === 1006 || e?.code === undefined ? 'serveur injoignable' : `connexion fermée (code ${e.code})`),
      onWebSocketError: () => this.signaler('serveur injoignable'),
      onStompError: (trame) => this.signaler(trame.headers['message'] || 'refusé par le serveur'),
      onDisconnect: () => this.connecte.set(false),
    });
    this.client.activate();
    this.recharger();
  }

  arreter(): void {
    clearInterval(this.minuteurHorloge);
    void this.client?.deactivate();
    this.client = undefined;
  }

  private signaler(cause: string): void {
    this.connecte.set(false);
    this.probleme.set(cause);
    console.warn(`Incidents en temps réel interrompus : ${cause} (nouvel essai dans 5 s)`);
  }

  /** Recharge les incidents actifs (au démarrage, à chaque reconnexion). */
  recharger(): void {
    this.lister({ actifs: true }).subscribe({
      next: (liste) => this.actifs.set(trierParUrgence(liste)),
      error: () => {
        // service indisponible : on garde la liste connue, le WebSocket se reconnectera
      },
    });
  }

  lister(filtres: FiltresIncidents = {}): Observable<Incident[]> {
    let params = new HttpParams();
    if (filtres.statut) params = params.set('statut', filtres.statut);
    if (filtres.priorite) params = params.set('priorite', filtres.priorite);
    if (filtres.porteur) params = params.set('porteur', filtres.porteur);
    if (filtres.actifs) params = params.set('actifs', 'true');
    return this.http.get<Incident[]>('/api/incidents', { params }).pipe(tap((liste) => this.caler(liste[0])));
  }

  detail(id: number): Observable<Incident> {
    return this.http.get<Incident>(`/api/incidents/${id}`).pipe(tap((i) => this.caler(i)));
  }

  synthese(): Observable<SyntheseIncidents> {
    return this.http.get<SyntheseIncidents>('/api/incidents/synthese');
  }

  acquitter(id: number): Observable<Incident> {
    return this.http.post<Incident>(`/api/incidents/${id}/acquittement`, null).pipe(tap((i) => this.appliquer(i)));
  }

  resoudre(id: number, commentaire: string): Observable<Incident> {
    return this.http.post<Incident>(`/api/incidents/${id}/resolution`, { commentaire }).pipe(tap((i) => this.appliquer(i)));
  }

  /** Nombre d'incidents que l'action groupée résoudrait maintenant (alertes toutes résolues, aucune intervention en cours). */
  resolvables(): Observable<{ nombre: number }> {
    return this.http.get<{ nombre: number }>('/api/incidents/resolvables');
  }

  /** Résout tous les incidents proposés à la résolution, avec le même commentaire. */
  resoudreGroupe(commentaire: string): Observable<{ resolus: number }> {
    return this.http.post<{ resolus: number }>('/api/incidents/resolution-groupee', { commentaire });
  }

  commenter(id: number, texte: string): Observable<Incident> {
    return this.http.post<Incident>(`/api/incidents/${id}/commentaires`, { texte }).pipe(tap((i) => this.appliquer(i)));
  }

  delaisSla(): Observable<SlaPriorite[]> {
    return this.http.get<SlaPriorite[]>('/api/incidents/sla');
  }

  modifierSla(priorite: PrioriteIncident, acquittementMinutes: number, resolutionMinutes: number): Observable<SlaPriorite[]> {
    return this.http.put<SlaPriorite[]>(`/api/incidents/sla/${priorite}`, { acquittementMinutes, resolutionMinutes });
  }

  /** Secondes avant une échéance (négatif = dépassée), à l'heure du serveur ; fait décompter les compteurs chaque seconde. */
  restantS(echeance: string): number {
    return Math.floor((Date.parse(echeance) - (this.maintenant() + this.decalageMs)) / 1000);
  }

  /** Compteur d'acquittement d'un incident : null si l'incident est déjà acquitté ou terminé. */
  restantAcquittementS(i: Incident): number | null {
    return i.restantAcquittementS === null ? null : this.restantS(i.echeanceAcquittement);
  }

  restantResolutionS(i: Incident): number | null {
    return i.restantResolutionS === null ? null : this.restantS(i.echeanceResolution);
  }

  /** Message reçu sur /user/queue/incidents. */
  traiterMessage(message: MessageIncident): void {
    this.appliquer(message.incident);
    if (message.type !== 'INCIDENT') {
      this.notifier(message);
    }
  }

  private caler(incident: Incident | undefined): void {
    if (incident?.heureServeur) {
      this.decalageMs = Date.parse(incident.heureServeur) - Date.now();
    }
  }

  private appliquer(incident: Incident): void {
    this.caler(incident);
    this.actifs.update((liste) => {
      const autres = liste.filter((i) => i.id !== incident.id);
      const actif = incident.statut === 'OUVERT' || incident.statut === 'ACQUITTE' || incident.statut === 'EN_INTERVENTION';
      return trierParUrgence(actif ? [...autres, incident] : autres);
    });
  }

  private notifier(message: MessageIncident): void {
    const notification: NotificationIncident = {
      id: this.prochainId++,
      niveau: message.type as NiveauEscalade,
      message: message.message ?? '',
      incidentId: message.incident.id,
      numero: message.incident.numero,
    };
    const gardees = this.notifications().slice(0, NOTIFICATIONS_MAX - 1);
    for (const ancienne of this.notifications().slice(NOTIFICATIONS_MAX - 1)) {
      this.fermerNotification(ancienne.id);
    }
    this.notifications.set([notification, ...gardees]);
    this.minuteursFermeture.set(notification.id, setTimeout(() => this.fermerNotification(notification.id), DUREE_NOTIFICATION_MS));
  }

  fermerNotification(id: number): void {
    clearTimeout(this.minuteursFermeture.get(id));
    this.minuteursFermeture.delete(id);
    this.notifications.update((liste) => liste.filter((n) => n.id !== id));
  }
}

const RANG_PRIORITE: Record<PrioriteIncident, number> = { CRITIQUE: 0, HAUTE: 1, MOYENNE: 2, BASSE: 3 };

/** Les plus urgents d'abord : priorité, puis échéance d'acquittement ou de résolution la plus proche. */
export function trierParUrgence(incidents: Incident[]): Incident[] {
  return [...incidents].sort((a, b) =>
    RANG_PRIORITE[a.priorite] - RANG_PRIORITE[b.priorite]
    || (a.statut === 'OUVERT' ? 0 : 1) - (b.statut === 'OUVERT' ? 0 : 1)
    || a.echeanceAcquittement.localeCompare(b.echeanceAcquittement));
}
