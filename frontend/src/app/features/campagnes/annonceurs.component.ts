import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { CampagnesService, messageErreurCampagne } from '../../core/api/campagnes.service';
import { Annonceur, LIBELLES_SECTEUR, SECTEURS_ANNONCEUR, SecteurAnnonceur } from '../../core/modeles';

/** Annonceurs (BF12) : nom, contact, secteur. Désactivation plutôt que suppression (les campagnes s'y rattachent). */
@Component({
  selector: 'app-annonceurs',
  standalone: true,
  imports: [FormsModule, RouterLink],
  styleUrl: './campagnes.component.css',
  template: `
    <div class="barre">
      <div>
        <h1>Annonceurs</h1>
        <p class="sous-titre">Les annonceurs commandent les campagnes d'affichage. Un annonceur désactivé ne peut plus recevoir de nouvelle campagne.</p>
      </div>
      <a class="bouton secondaire" routerLink="/campagnes">Retour aux campagnes</a>
    </div>

    @if (erreur(); as e) {
      <div class="bandeau erreur" role="alert">{{ e }}</div>
    }
    @if (succes(); as s) {
      <div class="bandeau succes" role="status">{{ s }}</div>
    }

    @if (peutGerer()) {
      <h2>{{ edition() ? "Modifier l'annonceur" : 'Nouvel annonceur' }}</h2>
      <form class="formulaire" (ngSubmit)="enregistrer()">
        <label>Nom de l'annonceur
          <input name="nom" [(ngModel)]="nom" required maxlength="120" />
        </label>
        <label>Nom du contact
          <input name="contactNom" [(ngModel)]="contactNom" required maxlength="120" />
        </label>
        <label>E-mail du contact
          <input name="courriel" type="email" [(ngModel)]="courriel" maxlength="200" />
        </label>
        <label>Téléphone du contact
          <input name="telephone" [(ngModel)]="telephone" maxlength="40" />
        </label>
        <label>Secteur d'activité
          <select name="secteur" [(ngModel)]="secteur">
            @for (s of secteurs; track s) {
              <option [value]="s">{{ libellesSecteur[s] }}</option>
            }
          </select>
        </label>
        @if (edition()) {
          <label class="case"><input type="checkbox" name="actif" [(ngModel)]="actif" /> Annonceur actif</label>
        }
        <div class="actions">
          <button type="submit">{{ edition() ? 'Enregistrer les modifications' : "Créer l'annonceur" }}</button>
          @if (edition()) {
            <button type="button" class="secondaire" (click)="annuler()">Annuler</button>
          }
        </div>
        <p class="discret">Renseignez au moins l'e-mail ou le téléphone du contact.</p>
      </form>
    }

    <h2>Liste des annonceurs</h2>
    @if (annonceurs().length === 0) {
      <p class="vide">Aucun annonceur pour le moment.</p>
    } @else {
      <table class="tableau">
        <thead>
          <tr><th>Annonceur</th><th>Contact</th><th>Coordonnées</th><th>Secteur</th><th>État</th><th></th></tr>
        </thead>
        <tbody>
          @for (a of annonceurs(); track a.id) {
            <tr>
              <td>{{ a.nom }}</td>
              <td>{{ a.contactNom }}</td>
              <td>{{ a.contactCourriel }}{{ a.contactCourriel && a.contactTelephone ? ' · ' : '' }}{{ a.contactTelephone }}</td>
              <td>{{ a.secteurLibelle }}</td>
              <td>{{ a.actif ? 'Actif' : 'Désactivé' }}</td>
              <td>@if (peutGerer()) { <button type="button" class="secondaire" (click)="modifier(a)">Modifier</button> }</td>
            </tr>
          }
        </tbody>
      </table>
    }
  `,
})
export class AnnonceursComponent implements OnInit {
  private readonly api = inject(CampagnesService);
  readonly auth = inject(AuthService);

  readonly annonceurs = signal<Annonceur[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly edition = signal<Annonceur | null>(null);
  readonly peutGerer = computed(() => this.auth.permissions().gererCampagnes);
  readonly secteurs = SECTEURS_ANNONCEUR;
  readonly libellesSecteur = LIBELLES_SECTEUR;

  nom = '';
  contactNom = '';
  courriel = '';
  telephone = '';
  secteur: SecteurAnnonceur = 'COMMERCE';
  actif = true;

  ngOnInit(): void {
    this.charger();
  }

  charger(): void {
    this.api.annonceurs().subscribe({
      next: (liste) => this.annonceurs.set(liste),
      error: (e) => this.erreur.set(messageErreurCampagne(e)),
    });
  }

  modifier(a: Annonceur): void {
    this.edition.set(a);
    this.nom = a.nom;
    this.contactNom = a.contactNom;
    this.courriel = a.contactCourriel ?? '';
    this.telephone = a.contactTelephone ?? '';
    this.secteur = a.secteur;
    this.actif = a.actif;
    this.succes.set(null);
    this.erreur.set(null);
  }

  annuler(): void {
    this.edition.set(null);
    this.vider();
  }

  enregistrer(): void {
    this.erreur.set(null);
    this.succes.set(null);
    const demande = {
      nom: this.nom,
      contactNom: this.contactNom,
      contactCourriel: this.courriel.trim() || null,
      contactTelephone: this.telephone.trim() || null,
      secteur: this.secteur,
    };
    const courant = this.edition();
    const appel = courant
      ? this.api.modifierAnnonceur(courant.id, { ...demande, actif: this.actif })
      : this.api.creerAnnonceur(demande);
    appel.subscribe({
      next: (a) => {
        this.succes.set(courant ? `Annonceur « ${a.nom} » modifié.` : `Annonceur « ${a.nom} » créé.`);
        this.annuler();
        this.charger();
      },
      error: (e) => this.erreur.set(messageErreurCampagne(e)),
    });
  }

  private vider(): void {
    this.nom = '';
    this.contactNom = '';
    this.courriel = '';
    this.telephone = '';
    this.secteur = 'COMMERCE';
    this.actif = true;
  }
}
