import { Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { IaService } from '../../core/api/ia.service';
import { DocumentConnaissance } from '../../core/modeles';

const TAILLE_MAX = 200_000;

/**
 * Base de connaissances de l'assistant IA (ADMIN) : documentation d'usage importée au premier démarrage, documents métier
 * ajoutés ici (Markdown ou texte, 200 000 caractères au plus) et retours d'expérience tirés des interventions terminées.
 * L'ajout et la suppression sont pris en compte immédiatement par l'assistant, sans redémarrage.
 */
@Component({
  selector: 'app-base-connaissances',
  standalone: true,
  imports: [DatePipe],
  template: `
    <header class="barre"><h1>Base de connaissances</h1></header>
    <p class="petit">Documents sur lesquels l'assistant IA fonde ses réponses. Les retours d'expérience viennent des rapports des interventions terminées.</p>
    @if (erreur()) { <p role="alert" class="erreur">{{ erreur() }}</p> }
    @if (succes()) { <p role="status" class="succes">{{ succes() }}</p> }

    <section class="bloc" aria-label="Ajouter un document">
      <h2>Ajouter un document</h2>
      <form (submit)="$event.preventDefault(); ajouter()">
        <label>Fichier Markdown ou texte
          <input type="file" accept=".md,.txt,text/markdown,text/plain" (change)="choisir($event)" />
        </label>
        <label>Nom du document
          <input type="text" [value]="nom()" (input)="nom.set($any($event.target).value)" maxlength="120" placeholder="ex. procedure-batterie.md" />
        </label>
        <label>Contenu
          <textarea rows="8" [value]="contenu()" (input)="contenu.set($any($event.target).value)"
                    placeholder="# Titre&#10;&#10;## Section&#10;&#10;Phrases complètes décrivant la règle ou la procédure."></textarea>
        </label>
        <span class="petit">{{ contenu().length }} / 200 000 caractères</span>
        <button type="submit" class="bouton" [disabled]="enCours() || !nom().trim() || !contenu().trim()">
          {{ enCours() ? 'Enregistrement…' : 'Ajouter à la base' }}
        </button>
      </form>
    </section>

    <section class="bloc" aria-label="Documents">
      <h2>Documents ({{ documents().length }})</h2>
      @if (documents().length === 0) {
        <p class="petit">Aucun document.</p>
      } @else {
        <table>
          <thead><tr><th>Source</th><th>Type</th><th>Passages</th><th>Date</th><th></th></tr></thead>
          <tbody>
            @for (d of documents(); track d.id) {
              <tr>
                <td>{{ d.source }}@if (d.porteurCode) { <span class="petit"> · {{ d.porteurCode }}</span> }</td>
                <td><span class="origine" [class.retour]="d.origine === 'RETOUR_EXPERIENCE'">{{ d.origine === 'RETOUR_EXPERIENCE' ? "Retour d'expérience" : 'Documentation' }}</span></td>
                <td>{{ d.passages }}</td>
                <td>{{ d.date | date: 'dd/MM/yyyy HH:mm' }}</td>
                <td><button type="button" class="bouton danger" (click)="supprimer(d)" [disabled]="enCours()">Supprimer</button></td>
              </tr>
            }
          </tbody>
        </table>
      }
    </section>
  `,
  styles: [`
    .bloc { margin: 16px 0; padding: 12px 16px; background: var(--surface); border: 1px solid var(--bordure); border-radius: 10px; }
    h2 { margin: 0 0 8px; font-size: 15px; }
    form { display: flex; flex-direction: column; gap: 8px; align-items: flex-start; }
    label { display: flex; flex-direction: column; gap: 4px; font-size: 13px; width: 100%; }
    textarea, input[type=text] { font: inherit; }
    table { width: 100%; text-align: left; border-collapse: collapse; }
    th { background: var(--entete-tableau); font-size: 12px; color: var(--texte-discret); }
    th, td { padding: 8px 10px; border-bottom: 1px solid var(--bordure); }
    .petit { font-size: 12px; color: var(--texte-discret); }
    .origine { display: inline-block; font-size: 11px; font-weight: 600; padding: 1px 8px; border-radius: 999px;
      border: 1px solid var(--bordure); color: var(--texte-discret); }
    .origine.retour { color: var(--accent); border-color: var(--accent); }
    .erreur { color: #e5604d; }
    .succes { color: #4caf7d; }
  `],
})
export class BaseConnaissancesComponent {
  private readonly ia = inject(IaService);
  readonly documents = signal<DocumentConnaissance[]>([]);
  readonly nom = signal('');
  readonly contenu = signal('');
  readonly enCours = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);

  constructor() {
    this.charger();
  }

  charger(): void {
    this.ia.documents().subscribe({
      next: (liste) => this.documents.set(liste),
      error: () => this.erreur.set('Service IA injoignable.'),
    });
  }

  choisir(evenement: Event): void {
    const fichier = (evenement.target as HTMLInputElement).files?.[0];
    if (!fichier) { return; }
    if (fichier.size > TAILLE_MAX * 4) { this.erreur.set('Fichier trop volumineux.'); return; }
    fichier.text().then((texte) => { this.nom.set(fichier.name); this.contenu.set(texte); });
  }

  ajouter(): void {
    this.enCours.set(true);
    this.erreur.set(null);
    this.succes.set(null);
    this.ia.ajouterDocument(this.nom().trim(), this.contenu()).subscribe({
      next: (d) => {
        this.succes.set(`Document « ${d.source} » ajouté (${d.passages} passages) : l'assistant l'utilise dès maintenant.`);
        this.nom.set(''); this.contenu.set(''); this.enCours.set(false); this.charger();
      },
      error: (e: HttpErrorResponse) => {
        this.erreur.set(e.status === 409 ? 'Un document portant ce nom existe déjà : supprimez-le d’abord.'
          : e.status === 422 ? (e.error?.detail ?? 'Document refusé.') : 'Ajout impossible.');
        this.enCours.set(false);
      },
    });
  }

  supprimer(d: DocumentConnaissance): void {
    if (!window.confirm(`Supprimer « ${d.source} » de la base de connaissances ?`)) { return; }
    this.enCours.set(true);
    this.erreur.set(null);
    this.succes.set(null);
    this.ia.supprimerDocument(d.id).subscribe({
      next: () => { this.succes.set(`Document « ${d.source} » supprimé.`); this.enCours.set(false); this.charger(); },
      error: () => { this.erreur.set('Suppression impossible.'); this.enCours.set(false); },
    });
  }
}
