import { Injectable, computed, inject, signal } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, tap } from 'rxjs';
import { Client } from '@stomp/stompjs';
import { AuthService } from '../auth/auth.service';
import { Alerte, DemandeRegle, EvenementAlerte, LIBELLES_SEVERITE, RANG_SEVERITE, RegleAlerte, Severite } from '../modeles';

/** Durée d'affichage d'une notification. */
const DUREE_NOTIFICATION_MS = 10000;
/** Les alertes reçues dans cette fenêtre sont regroupées en une seule notification. */
const FENETRE_REGROUPEMENT_MS = 1000;
/** Une rafale qui arrive peu après une notification la complète au lieu d'en créer une nouvelle. */
const DELAI_FUSION_MS = 5000;
const NOTIFICATIONS_MAX = 4;

/** Une notification à l'écran : une seule alerte, ou une rafale regroupée. */
export interface NotificationAlertes {
  id: number;
  /** Les plus graves d'abord. */
  alertes: Alerte[];
  creeeA: number;
}

/**
 * Accès au service Alertes : API REST (via la gateway, /api/alertes, /api/regles) et temps réel par
 * WebSocket STOMP (/ws?access_token=..., abonnement à /user/queue/alertes : le serveur n'y envoie que les alertes
 * que l'utilisateur a le droit de voir). Tient la liste des alertes actives pour toute l'application.
 */
@Injectable({ providedIn: 'root' })
export class AlertesService {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private client?: Client;

  /** Alertes OUVERTE ou ACQUITTEE, les plus graves puis les plus récentes d'abord. */
  readonly actives = signal<Alerte[]>([]);
  /** Nouvelles alertes à signaler à l'écran (bandeaux temporaires, rafales regroupées). */
  readonly notifications = signal<NotificationAlertes[]>([]);
  readonly connecte = signal(false);
  /** Cause de la dernière coupure du temps réel (affichée au lieu d'un « Reconnexion… » sans fin), null si connecté. */
  readonly probleme = signal<string | null>(null);

  /** Compteur de l'en-tête : alertes que personne n'a encore acquittées. */
  readonly nonAcquittees = computed(() => this.actives().filter((a) => a.statut === 'OUVERTE').length);
  readonly critiqueNonAcquittee = computed(() =>
    this.actives().some((a) => a.statut === 'OUVERTE' && a.severite === 'CRITIQUE'),
  );

  private tampon: Alerte[] = [];
  private minuteurTampon?: ReturnType<typeof setTimeout>;
  private readonly minuteursFermeture = new Map<number, ReturnType<typeof setTimeout>>();
  private prochainId = 1;

  /** Démarre le temps réel (une seule fois) : connexion STOMP avec reconnexion automatique. */
  demarrer(): void {
    if (this.client) {
      return;
    }
    const protocole = location.protocol === 'https:' ? 'wss' : 'ws';
    this.client = new Client({
      reconnectDelay: 5000,
      heartbeatIncoming: 10000,
      heartbeatOutgoing: 10000,
      // Avant chaque (re)connexion : jeton frais. Un navigateur ne peut pas mettre d'en-tête sur un WebSocket,
      // le jeton va donc dans l'URL (accepté pour /ws seulement, par la gateway et le service Alertes).
      beforeConnect: async () => {
        try {
          const jeton = await this.auth.jetonValide();
          this.client!.brokerURL = `${protocole}://${location.host}/ws?access_token=${encodeURIComponent(jeton)}`;
        } catch {
          this.signaler('session expirée, reconnectez-vous');
        }
      },
      onConnect: () => {
        this.connecte.set(true);
        this.probleme.set(null);
        this.client!.subscribe('/user/queue/alertes', (message) => this.traiterEvenement(JSON.parse(message.body)));
        // Rattrape ce qui a pu se passer pendant une coupure.
        this.recharger();
      },
      onWebSocketClose: (e: CloseEvent) =>
        this.signaler(e?.code === 1006 || e?.code === undefined ? 'serveur injoignable' : `connexion fermée (code ${e.code})`),
      onWebSocketError: () => this.signaler('serveur injoignable'),
      // refus côté serveur (droits, jeton) : le message STOMP ERROR en donne la raison
      onStompError: (trame) => this.signaler(trame.headers['message'] || 'refusé par le serveur'),
      onDisconnect: () => this.connecte.set(false),
    });
    this.client.activate();
    this.recharger();
  }

  private signaler(cause: string): void {
    this.connecte.set(false);
    this.probleme.set(cause);
    console.warn(`Alertes en temps réel interrompues : ${cause} (nouvel essai dans 5 s)`);
  }

  recharger(): void {
    const params = new HttpParams().append('statut', 'OUVERTE').append('statut', 'ACQUITTEE');
    this.http.get<Alerte[]>('/api/alertes', { params }).subscribe({
      next: (alertes) => this.actives.set(trier(alertes)),
      error: () => {
        // service Alertes indisponible : on garde la liste connue, le WebSocket se reconnectera
      },
    });
  }

  acquitter(id: number): Observable<Alerte> {
    return this.http.post<Alerte>(`/api/alertes/${id}/acquitter`, null).pipe(tap((a) => this.appliquer(a)));
  }

  fermerNotification(id: number): void {
    clearTimeout(this.minuteursFermeture.get(id));
    this.minuteursFermeture.delete(id);
    this.notifications.update((liste) => liste.filter((n) => n.id !== id));
  }

  regles(): Observable<RegleAlerte[]> {
    return this.http.get<RegleAlerte[]>('/api/regles');
  }

  modifierRegle(id: number, demande: DemandeRegle): Observable<RegleAlerte> {
    return this.http.put<RegleAlerte>(`/api/regles/${id}`, demande);
  }

  /** Message reçu sur /topic/alertes. */
  traiterEvenement(evenement: EvenementAlerte): void {
    this.appliquer(evenement.alerte);
    if (evenement.type === 'NOUVELLE' && evenement.alerte.statut === 'OUVERTE') {
      this.mettreEnAttente(evenement.alerte);
    }
  }

  private appliquer(alerte: Alerte): void {
    this.actives.update((liste) => {
      const autres = liste.filter((a) => a.id !== alerte.id);
      const active = alerte.statut === 'OUVERTE' || alerte.statut === 'ACQUITTEE';
      return trier(active ? [...autres, alerte] : autres);
    });
    if (alerte.statut !== 'OUVERTE') {
      this.retirerDesNotifications(alerte.id);
    }
  }

  /** Les alertes d'une même rafale (ex. tout le parc hors ligne) partent ensemble à la fin de la fenêtre. */
  private mettreEnAttente(alerte: Alerte): void {
    this.tampon.push(alerte);
    this.minuteurTampon ??= setTimeout(() => this.publierTampon(), FENETRE_REGROUPEMENT_MS);
  }

  private publierTampon(): void {
    const nouvelles = this.tampon;
    this.tampon = [];
    this.minuteurTampon = undefined;
    if (nouvelles.length === 0) {
      return;
    }
    const maintenant = Date.now();
    const recente = this.notifications()[0];
    if (recente && maintenant - recente.creeeA < DELAI_FUSION_MS) {
      const fusion = { ...recente, alertes: trier(sansDoublons([...nouvelles, ...recente.alertes])) };
      this.notifications.update((liste) => [fusion, ...liste.slice(1)]);
      this.programmerFermeture(fusion.id);
      return;
    }
    const notification: NotificationAlertes = { id: this.prochainId++, alertes: trier(nouvelles), creeeA: maintenant };
    const conservees = this.notifications().slice(0, NOTIFICATIONS_MAX - 1);
    for (const ancienne of this.notifications().slice(NOTIFICATIONS_MAX - 1)) {
      this.fermerNotification(ancienne.id);
    }
    this.notifications.set([notification, ...conservees]);
    this.programmerFermeture(notification.id);
  }

  private programmerFermeture(id: number): void {
    clearTimeout(this.minuteursFermeture.get(id));
    this.minuteursFermeture.set(id, setTimeout(() => this.fermerNotification(id), DUREE_NOTIFICATION_MS));
  }

  /** Une alerte acquittée ou résolue ne mérite plus d'être signalée. */
  private retirerDesNotifications(id: number): void {
    this.tampon = this.tampon.filter((a) => a.id !== id);
    const vides: number[] = [];
    this.notifications.update((liste) =>
      liste.map((n) => {
        const alertes = n.alertes.filter((a) => a.id !== id);
        if (alertes.length === 0) {
          vides.push(n.id);
        }
        return alertes.length === n.alertes.length ? n : { ...n, alertes };
      }),
    );
    vides.forEach((v) => this.fermerNotification(v));
  }
}

/** Titre et détail d'une notification, ex. « 27 nouvelles alertes critiques ». */
export function resumerNotification(alertes: Alerte[]): { titre: string; repartition: string | null; severite: Severite } {
  const severite = alertes.reduce<Severite>(
    (pire, a) => (RANG_SEVERITE[a.severite] < RANG_SEVERITE[pire] ? a.severite : pire), 'MINEURE');
  if (alertes.length === 1) {
    return { titre: `Nouvelle alerte ${LIBELLES_SEVERITE[severite].toLowerCase()}`, repartition: null, severite };
  }
  const comptes = (['CRITIQUE', 'MAJEURE', 'MINEURE'] as Severite[])
    .map((s) => ({ s, n: alertes.filter((a) => a.severite === s).length }))
    .filter((c) => c.n > 0);
  if (comptes.length === 1) {
    return { titre: `${alertes.length} nouvelles alertes ${pluriel(severite, alertes.length)}`, repartition: null, severite };
  }
  return {
    titre: `${alertes.length} nouvelles alertes`,
    repartition: comptes.map((c) => `${c.n} ${pluriel(c.s, c.n)}`).join(' · '),
    severite,
  };
}

/** « TN-SOU-001, TN-SFX-002, TN-TUN-003 et 24 autres ». */
export function listerPorteurs(alertes: Alerte[], maximum = 3): string {
  const codes = [...new Set(alertes.map((a) => a.porteurCode))];
  const affiches = codes.slice(0, maximum).join(', ');
  const reste = codes.length - maximum;
  return reste > 0 ? `${affiches} et ${reste} ${reste > 1 ? 'autres' : 'autre'}` : affiches;
}

function pluriel(severite: Severite, nombre: number): string {
  const mot = LIBELLES_SEVERITE[severite].toLowerCase();
  return nombre > 1 ? `${mot}s` : mot;
}

function sansDoublons(alertes: Alerte[]): Alerte[] {
  const vues = new Set<number>();
  return alertes.filter((a) => !vues.has(a.id) && vues.add(a.id));
}

function trier(alertes: Alerte[]): Alerte[] {
  return [...alertes].sort(
    (a, b) => RANG_SEVERITE[a.severite] - RANG_SEVERITE[b.severite] || b.ouverteAt.localeCompare(a.ouverteAt),
  );
}
