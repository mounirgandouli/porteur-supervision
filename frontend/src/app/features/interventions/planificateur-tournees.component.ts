import { Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { forkJoin } from 'rxjs';
import { ParcService } from '../../core/api/parc.service';
import { InterventionsService, messageErreurIntervention } from '../../core/api/interventions.service';
import { FicheParc, Intervention, Technicien } from '../../core/modeles';
import {
  calculerPlanTournees, FUSEAU_PLANIFICATION, jourTunis, TacheTournee, TechnicienTournee,
} from './planificateur-tournees';

/**
 * Aide à la décision pour les tournées : propose, ne décide pas. Rien n'est affecté sans la confirmation d'une
 * personne ; ce n'est pas une optimisation d'itinéraire (distances à vol d'oiseau, ni départ, ni durée, ni trafic).
 */
@Component({
  selector: 'app-planificateur-tournees',
  standalone: true,
  imports: [DatePipe],
  template: `
    <section class="panneau planificateur" aria-label="Aide à la décision pour les tournées">
      <div class="entete">
        <div>
          <h2>Aide à la décision : proposition de tournées</h2>
          <p class="avertissement">Ceci est une suggestion, pas un ordre. Rien n'est modifié tant que vous ne confirmez pas une affectation, et vous pouvez choisir un autre technicien depuis la liste des interventions.</p>
        </div>
        <div class="commandes">
          <label>Jour (heure de Tunis) <input type="date" [value]="jour()" (change)="changerJour($any($event.target).value)" /></label>
          <button class="bouton" type="button" (click)="charger()" [disabled]="chargement()">Actualiser</button>
        </div>
      </div>

      <p class="limites">Méthode : les urgences passent d'abord, puis la proximité géographique entre Porteurs. Les affectations suggérées équilibrent la charge réelle du jour (visites du jour déjà assignées et interventions en cours), et seuls les techniciens actifs sont proposés. Les distances sont des estimations à vol d'oiseau entre sites ; aucun départ du technicien, aucune disponibilité, durée de visite ni trafic n'est renseigné. Les jours sont ceux du fuseau {{ fuseau }}.</p>
      @if (erreur()) { <p class="erreur" role="alert">{{ erreur() }}</p> }
      @if (succes()) { <p class="succes" role="status">{{ succes() }}</p> }
      @if (chargement()) {
        <p>Calcul des propositions…</p>
      } @else if (plan().tournees.length === 0 && plan().sansTechnicienDisponible.length === 0) {
        <p class="vide">Aucune intervention planifiée pour le {{ jour() | date:'dd/MM/yyyy' }}.</p>
      } @else {
        @for (tournee of plan().tournees; track tournee.technicien.identifiant) {
          <article class="tournee">
            <header>
              <h3>{{ tournee.technicien.nom }}</h3>
              <span>{{ tournee.etapes.length }} visite(s) · {{ tournee.distanceInterSitesKm }} km estimés entre sites</span>
            </header>
            @if (tournee.chargeDuJourAvantPlanification > 0) {
              <p class="discret">Charge du jour déjà assignée : {{ tournee.chargeDuJourAvantPlanification }} intervention(s) (visites du jour et interventions en cours).</p>
            }
            <ol>
              @for (etape of tournee.etapes; track etape.intervention.id) {
                <li>
                  <div class="details">
                    <strong>#{{ etape.intervention.id }} · {{ etape.intervention.porteurCode }}</strong>
                    <span>{{ etape.intervention.titre }} · {{ etape.ville ?? 'position du Porteur inconnue' }} · {{ etape.intervention.priorite }}</span>
                    @if ($first) { <span class="discret">Premier arrêt ; position de départ du technicien inconnue.</span> }
                    @else if (etape.distanceDepuisEtapePrecedenteKm !== null) {
                      <span class="discret">Environ {{ etape.distanceDepuisEtapePrecedenteKm }} km depuis l'arrêt précédent.</span>
                    } @else { <span class="discret">Distance indisponible : coordonnées manquantes.</span> }
                  </div>
                  @if (etape.affectationSuggeree) {
                    <button type="button" class="bouton principal" [disabled]="enCours() === etape.intervention.id"
                      (click)="confirmerAffectation(etape.intervention.id, tournee.technicien)">
                      {{ enCours() === etape.intervention.id ? 'Affectation…' : 'Confirmer cette affectation' }}
                    </button>
                  } @else { <span class="deja-assignee">Déjà assignée</span> }
                </li>
              }
            </ol>
          </article>
        }
        @if (plan().sansTechnicienDisponible.length > 0) {
          <div class="non-assignees">
            <strong>{{ plan().sansTechnicienDisponible.length }} intervention(s) sans technicien proposé</strong>
            <p>Aucun technicien n'a été retourné par l'annuaire. Ces interventions restent non assignées.</p>
            @for (i of plan().sansTechnicienDisponible; track i.id) { <span>#{{ i.id }} · {{ i.porteurCode }} · {{ i.priorite }}</span> }
          </div>
        }
        @if (plan().ecartees.length > 0) {
          <div class="ecartees" role="alert">
            <strong>{{ plan().ecartees.length }} intervention(s) écartée(s) de la proposition</strong>
            <p>Elles sont assignées à un technicien qui n'est plus disponible ; elles ne sont pas reprises dans les tournées ci-dessus. À réaffecter par une personne.</p>
            @for (e of plan().ecartees; track e.intervention.id) {
              <span>#{{ e.intervention.id }} · {{ e.intervention.porteurCode }} · {{ e.intervention.priorite }} · assignée à {{ e.technicienNom ?? e.technicienIdentifiant }}
                ({{ e.motif === 'TECHNICIEN_DESACTIVE' ? 'compte désactivé' : 'absent de l\'annuaire des techniciens' }})</span>
            }
          </div>
        }
        @if (plan().sansPosition > 0) {
          <p class="discret">{{ plan().sansPosition }} intervention(s) ont une position de Porteur inconnue ; elles sont conservées dans la proposition sans distance calculée.</p>
        }
      }
    </section>
  `,
  styles: [`
    .planificateur { margin-bottom: 16px; }
    .entete, .entete > div, .commandes, .tournee header, .tournee li { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
    .entete { align-items: flex-start; flex-wrap: wrap; }
    h2 { margin: 0 0 4px; font-size: 18px; }
    h3 { margin: 0; }
    p { color: var(--texte-discret); }
    .entete p { margin: 0; }
    .commandes label { display: flex; align-items: center; gap: 8px; }
    .commandes input { padding: 7px; border: 1px solid var(--bordure); border-radius: 6px; color: inherit; background: var(--surface); }
    .limites, .discret { color: var(--texte-discret); font-size: 12px; }
    .limites { line-height: 1.5; }
    .tournee { border-top: 1px solid var(--bordure); padding-top: 12px; margin-top: 12px; }
    .tournee header span { font-size: 13px; color: var(--texte-discret); }
    .tournee ol { padding-left: 26px; }
    .tournee li { align-items: flex-start; padding: 8px 0; border-bottom: 1px solid var(--bordure); }
    .details { display: flex; flex-direction: column; gap: 3px; }
    .details span { font-size: 13px; }
    .bouton { border: 1px solid var(--bordure); border-radius: 6px; padding: 7px 10px; background: var(--surface); color: var(--texte); cursor: pointer; }
    .bouton.principal { background: var(--accent); color: var(--accent-fonce); border-color: var(--accent); font-weight: 600; }
    .bouton:disabled { opacity: .6; cursor: wait; }
    .deja-assignee { font-size: 12px; color: var(--texte-discret); }
    .non-assignees, .ecartees { margin-top: 12px; padding: 10px; border: 1px solid var(--bordure); border-radius: 6px; }
    .ecartees { border-color: var(--alerte); }
    .avertissement { font-size: 13px; }
    .non-assignees p, .ecartees p { margin: 4px 0; font-size: 13px; }
    .non-assignees span, .ecartees span { display: block; font-size: 13px; }
    .erreur { color: var(--panne); } .succes { color: var(--ok); }
    .vide { text-align: center; padding: 12px; }
    @media (max-width: 700px) { .tournee li { flex-direction: column; } .commandes { width: 100%; justify-content: flex-start; } }
  `],
})
export class PlanificateurTourneesComponent {
  private readonly api = inject(InterventionsService);
  private readonly parc = inject(ParcService);
  readonly fuseau = FUSEAU_PLANIFICATION;
  readonly jour = signal(jourTunis());
  readonly interventions = signal<Intervention[]>([]);
  readonly techniciens = signal<Technicien[]>([]);
  readonly positions = signal<FicheParc[]>([]);
  readonly chargement = signal(false);
  readonly enCours = signal<number | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly plan = computed(() => calculerPlanTournees(
    this.interventions().map((i) => this.tache(i)),
    this.techniciens().map((t) => ({ identifiant: t.identifiant, nom: t.nom, actif: t.actif })),
    this.positions().map((p) => ({ code: p.code, ville: p.ville, latitude: p.latitude, longitude: p.longitude })),
    this.jour(),
  ));

  constructor() { this.charger(); }

  charger(): void {
    this.chargement.set(true);
    this.erreur.set(null);
    // Le jour demandé est lu directement (sans la fenêtre des interventions récentes) ; les interventions en cours,
    // quelle que soit leur date, comptent dans la charge réelle du jour.
    forkJoin({
      duJour: this.api.lister({ datePrevue: this.jour() }),
      enCours: this.api.lister({ statut: 'EN_COURS' }),
      techniciens: this.api.techniciens(),
      parc: this.parc.lister(false),
    }).subscribe({
      next: (donnees) => {
        const parId = new Map([...donnees.duJour, ...donnees.enCours].map((i) => [i.id, i]));
        this.interventions.set([...parId.values()]);
        this.techniciens.set(donnees.techniciens);
        this.positions.set(donnees.parc);
        this.chargement.set(false);
      },
      error: (e) => {
        this.erreur.set(messageErreurIntervention(e));
        this.chargement.set(false);
      },
    });
  }

  changerJour(jour: string): void {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(jour)) return;
    this.jour.set(jour);
    this.succes.set(null);
    this.charger();
  }

  confirmerAffectation(id: number, technicien: TechnicienTournee): void {
    this.enCours.set(id);
    this.erreur.set(null);
    this.succes.set(null);
    this.api.assigner(id, technicien.identifiant).subscribe({
      next: (miseAJour) => {
        this.interventions.update((liste) => liste.map((i) => i.id === miseAJour.id ? miseAJour : i));
        this.enCours.set(null);
        this.succes.set(`Intervention #${miseAJour.id} affectée à ${miseAJour.technicienNom ?? technicien.nom}.`);
      },
      error: (e) => {
        this.enCours.set(null);
        this.erreur.set(messageErreurIntervention(e));
      },
    });
  }

  private tache(i: Intervention): TacheTournee {
    return { id: i.id, porteurCode: i.porteurCode, titre: i.titre, priorite: i.priorite,
      datePrevue: i.datePrevue, statut: i.statut, technicien: i.technicien, technicienNom: i.technicienNom };
  }
}
