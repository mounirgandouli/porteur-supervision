import { Injectable, inject, signal } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, tap } from 'rxjs';
import { Client } from '@stomp/stompjs';
import { AuthService } from '../auth/auth.service';
import { Commande, DemandeCommande, RANG_STATUT_COMMANDE } from '../modeles';

/** Nombre de commandes gardées par Porteur dans le panneau de détail. */
export const TAILLE_HISTORIQUE = 8;

/**
 * Accès au service Commandes (BF6) : envoi et historique par l'API (/api/commandes), suivi des statuts en temps
 * réel par WebSocket STOMP (/ws/commandes?access_token=..., abonnement à /topic/commandes).
 * Seuls les Porteurs dont on a chargé l'historique (panneau de détail ouvert) sont suivis.
 */
@Injectable({ providedIn: 'root' })
export class CommandesService {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private client?: Client;

  /** Dernières commandes de chaque Porteur suivi, les plus récentes d'abord. */
  readonly parPorteur = signal<Record<string, Commande[]>>({});
  readonly connecte = signal(false);

  /** Démarre le temps réel (une seule fois), au premier panneau de détail ouvert. */
  demarrer(): void {
    if (this.client) {
      return;
    }
    const protocole = location.protocol === 'https:' ? 'wss' : 'ws';
    this.client = new Client({
      reconnectDelay: 5000,
      heartbeatIncoming: 10000,
      heartbeatOutgoing: 10000,
      // Jeton frais avant chaque (re)connexion, dans l'URL : un navigateur ne peut pas mettre d'en-tête sur un WebSocket.
      beforeConnect: async () => {
        const jeton = await this.auth.jetonValide();
        this.client!.brokerURL = `${protocole}://${location.host}/ws/commandes?access_token=${encodeURIComponent(jeton)}`;
      },
      onConnect: () => {
        this.connecte.set(true);
        this.client!.subscribe('/topic/commandes', (message) => this.appliquer(JSON.parse(message.body)));
        // Rattrape les changements manqués pendant une coupure.
        Object.keys(this.parPorteur()).forEach((code) => this.charger(code));
      },
      onWebSocketClose: () => this.connecte.set(false),
    });
    this.client.activate();
  }

  /** Historique d'un Porteur ; il est ensuite tenu à jour par le WebSocket. */
  charger(code: string): void {
    const params = new HttpParams().set('porteur', code).set('limite', TAILLE_HISTORIQUE);
    this.http.get<Commande[]>('/api/commandes', { params }).subscribe({
      next: (commandes) => {
        this.parPorteur.update((tout) => ({ ...tout, [code]: [] }));
        commandes.forEach((c) => this.appliquer(c));
      },
      error: () => {
        // service Commandes indisponible : liste vide, le panneau reste utilisable
        this.parPorteur.update((tout) => ({ ...tout, [code]: tout[code] ?? [] }));
      },
    });
  }

  envoyer(demande: DemandeCommande): Observable<Commande> {
    return this.http.post<Commande>('/api/commandes', demande).pipe(tap((c) => this.appliquer(c)));
  }

  /**
   * Intègre une commande reçue (REST ou WebSocket). Les messages peuvent se croiser (réponse du POST après
   * l'accusé reçu par WebSocket) : on garde toujours la version la plus avancée dans le cycle de vie.
   */
  appliquer(commande: Commande): void {
    this.parPorteur.update((tout) => {
      const liste = tout[commande.porteurCode];
      if (!liste) {
        return tout; // Porteur non suivi
      }
      const connue = liste.find((c) => c.id === commande.id);
      if (connue && RANG_STATUT_COMMANDE[connue.statut] > RANG_STATUT_COMMANDE[commande.statut]) {
        return tout;
      }
      const autres = liste.filter((c) => c.id !== commande.id);
      const triee = [...autres, commande].sort((a, b) => b.id - a.id).slice(0, TAILLE_HISTORIQUE);
      return { ...tout, [commande.porteurCode]: triee };
    });
  }
}
