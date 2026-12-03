import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import {
  CONTENUS_ECRAN,
  COULEURS_STATUT_COMMANDE,
  Commande,
  DemandeCommande,
  LIBELLES_STATUT_COMMANDE,
  Porteur,
  commandeEnCours,
  depuisCommande,
  libelleCommande,
} from '../../core/modeles';
import { AuthService } from '../../core/auth/auth.service';
import { CommandesService } from '../../core/api/commandes.service';

interface ActionCommande {
  cle: string;
  demande: DemandeCommande;
  libelle: string;
}

/**
 * Section « Commandes » du panneau de détail (BF6) : actions possibles selon le type et l'état du Porteur
 * (ADMIN et OPERATEUR), confirmation avant envoi, statut suivi en temps réel et dernières commandes (tous les rôles).
 */
@Component({
  selector: 'app-commandes-porteur',
  standalone: true,
  imports: [DatePipe, RouterLink],
  template: `
    <section class="commandes" aria-labelledby="titre-commandes">
      <h3 id="titre-commandes">Commandes</h3>

      @if (peutEnvoyer()) {
        @if (indisponibilite(); as raison) {
          <p class="discret indisponible">{{ raison }}</p>
        } @else {
          <div class="actions">
            @for (a of actions(); track a.cle) {
              <button type="button" (click)="choisir(a)" [disabled]="occupe()">{{ a.libelle }}</button>
            }
          </div>
          @if (porteur().type !== 'D') {
            <label class="contenu">
              Contenu
              <select [disabled]="occupe()" (change)="contenu.set($any($event.target).value)">
                @for (c of contenus; track c.id) {
                  <option [value]="c.id" [selected]="c.id === contenu()">{{ c.libelle }}</option>
                }
              </select>
              <button type="button" (click)="choisir(actionContenu())" [disabled]="occupe()">Afficher</button>
            </label>
          }
          @if (aConfirmer(); as a) {
            <div class="confirmation" role="alertdialog" aria-labelledby="question-commande">
              <p id="question-commande">Envoyer « {{ a.libelle }} » à {{ porteur().code }} ?</p>
              <button type="button" class="confirmer" (click)="confirmer()" [disabled]="envoiEnCours()">Confirmer</button>
              <button type="button" (click)="aConfirmer.set(null)" [disabled]="envoiEnCours()">Annuler</button>
            </div>
          }
          @if (enCours()) {
            <p class="discret" role="status">Commande en cours : attendez son résultat avant d'en envoyer une autre.</p>
          }
          @if (erreur(); as e) {
            <p class="erreur" role="alert">{{ e }}</p>
          }
        }
      }

      <ul class="historique" aria-label="Dernières commandes">
        @for (c of historique(); track c.id) {
          <li>
            <div class="ligne">
              <span class="nom">{{ libelle(c) }}</span>
              <span class="statut" [style.--c]="couleurs[c.statut]">{{ libellesStatut[c.statut] }}</span>
            </div>
            <div class="discret">
              {{ c.creeLe | date: 'HH:mm:ss' }} · {{ c.auteur }}@if (c.message) { · {{ c.message }}}
            </div>
            @if (peutCreerIntervention() && (c.statut === 'ECHOUEE' || c.statut === 'EXPIREE')) {
              <a class="intervention" routerLink="/interventions" [queryParams]="depuisCommande(c)">Créer une intervention</a>
            }
          </li>
        } @empty {
          <li class="discret">Aucune commande récente.</li>
        }
      </ul>
    </section>
  `,
  styles: [`
    :host { display: block; }
    .commandes { margin-top: 8px; padding-top: 4px; border-top: 1px solid var(--bordure); }
    h3 { margin: 20px 0 8px; font-size: 14px; text-transform: uppercase; letter-spacing: .04em; color: var(--texte-discret); }
    .discret { margin: 2px 0 0; color: var(--texte-discret); font-size: 12px; }
    .indisponible { font-size: 13px; }
    .actions { display: flex; flex-wrap: wrap; gap: 6px; }
    button { font: inherit; font-size: 12px; font-weight: 500; padding: 5px 10px; border-radius: 6px;
             border: 1px solid var(--bordure); background: var(--surface); color: var(--texte); cursor: pointer; }
    button:hover:not(:disabled) { background: var(--survol); }
    button:disabled { opacity: 0.45; cursor: default; }
    .contenu { display: flex; align-items: center; gap: 6px; margin-top: 8px; font-size: 12px; color: var(--texte-discret); }
    .contenu select { font: inherit; font-size: 12px; padding: 4px 6px; border-radius: 6px; border: 1px solid var(--bordure);
                      background: var(--surface); color: var(--texte); min-width: 0; flex: 1; }
    .confirmation { margin-top: 10px; padding: 10px; border-radius: 8px; border: 1px solid var(--bordure); background: var(--survol);
                    display: flex; flex-wrap: wrap; align-items: center; gap: 6px; }
    .confirmation p { margin: 0 0 4px; width: 100%; font-size: 13px; font-weight: 600; }
    .confirmer { background: var(--accent); color: var(--accent-fonce); border-color: var(--accent); font-weight: 600; }
    .confirmer:hover:not(:disabled) { background: var(--accent); color: var(--accent-fonce); opacity: .9; }
    .erreur { margin: 8px 0 0; font-size: 12px; color: var(--panne); }
    .historique { list-style: none; margin: 12px 0 0; padding: 0; display: flex; flex-direction: column; gap: 8px; font-size: 13px; }
    .ligne { display: flex; justify-content: space-between; align-items: baseline; gap: 8px; }
    .nom { font-weight: 500; }
    .intervention { display: inline-block; margin-top: 2px; font-size: 12px; font-weight: 500; color: var(--texte); }
    .statut { flex: none; padding: 1px 7px; border-radius: 999px; font-size: 11px; font-weight: 600;
              color: var(--c); background: color-mix(in srgb, var(--c) 15%, transparent); border: 1px solid color-mix(in srgb, var(--c) 35%, transparent); }
  `],
})
export class CommandesPorteurComponent {
  readonly porteur = input.required<Porteur>();

  private readonly commandes = inject(CommandesService);
  private readonly auth = inject(AuthService);

  readonly contenus = CONTENUS_ECRAN;
  readonly couleurs = COULEURS_STATUT_COMMANDE;
  readonly libellesStatut = LIBELLES_STATUT_COMMANDE;
  readonly libelle = libelleCommande;

  readonly contenu = signal(CONTENUS_ECRAN[0].id);
  readonly aConfirmer = signal<ActionCommande | null>(null);
  readonly envoiEnCours = signal(false);
  readonly erreur = signal<string | null>(null);

  readonly peutEnvoyer = computed(() => this.auth.permissions().envoyerCommandes);
  /** Une commande échouée ou expirée appelle souvent une intervention sur site (BF7). */
  readonly peutCreerIntervention = computed(() => this.auth.permissions().gererInterventions);
  readonly depuisCommande = depuisCommande;
  readonly historique = computed<Commande[]>(() => this.commandes.parPorteur()[this.porteur().code] ?? []);
  readonly enCours = computed(() => this.historique().some(commandeEnCours));
  /** Une commande à la fois par Porteur : pas de nouvel envoi tant que la précédente n'est pas terminée. */
  readonly occupe = computed(() => this.enCours() || this.envoiEnCours() || this.aConfirmer() !== null);

  /** Mêmes refus que le service Commandes, pour ne pas proposer une action vouée à l'échec. */
  readonly indisponibilite = computed<string | null>(() => {
    const p = this.porteur();
    if (p.statutParc === 'RETIRE') {
      return 'Porteur retiré du parc : aucune commande possible.';
    }
    if (p.statutParc === 'EN_MAINTENANCE') {
      return 'Porteur en maintenance : commandes indisponibles pendant l’intervention.';
    }
    if (p.statut === 'HORS_LIGNE') {
      return 'Porteur hors ligne : il ne recevrait pas la commande.';
    }
    return null;
  });

  readonly actions = computed<ActionCommande[]>(() => {
    const p = this.porteur();
    const action = (cle: string, type: DemandeCommande['type'], parametres: Record<string, unknown>): ActionCommande => {
      const demande = { porteurCode: p.code, type, parametres };
      return { cle, demande, libelle: libelleCommande(demande) };
    };
    return [
      ...(p.type !== 'D' ? [action('ecran', 'REDEMARRER_COEUR', { coeur: 'ECRAN' })] : []),
      action('routeur', 'REDEMARRER_COEUR', { coeur: 'ROUTEUR' }),
      action('capteurs', 'REDEMARRER_COEUR', { coeur: 'CAPTEURS' }),
      action('economie', 'MODE_ECONOMIE', { actif: !p.modeEconomie }),
    ];
  });

  readonly actionContenu = computed<ActionCommande>(() => {
    const demande: DemandeCommande = {
      porteurCode: this.porteur().code, type: 'CHANGER_CONTENU_ECRAN', parametres: { contenuId: this.contenu() },
    };
    return { cle: 'contenu', demande, libelle: libelleCommande(demande) };
  });

  constructor() {
    this.commandes.demarrer();
    // Nouveau Porteur affiché : son historique, et on oublie la confirmation ou l'erreur du précédent.
    effect(() => {
      const code = this.porteur().code;
      untracked(() => {
        this.aConfirmer.set(null);
        this.erreur.set(null);
        this.commandes.charger(code);
      });
    });
  }

  choisir(action: ActionCommande): void {
    this.erreur.set(null);
    this.aConfirmer.set(action);
  }

  confirmer(): void {
    const action = this.aConfirmer();
    if (!action) {
      return;
    }
    this.envoiEnCours.set(true);
    this.commandes.envoyer(action.demande).subscribe({
      next: () => {
        this.envoiEnCours.set(false);
        this.aConfirmer.set(null);
      },
      error: (e) => {
        this.envoiEnCours.set(false);
        this.aConfirmer.set(null);
        this.erreur.set(e?.error?.detail ?? 'Commande impossible (service Commandes injoignable ?).');
      },
    });
  }
}
