import { Component, inject, input, signal } from '@angular/core';
import { IaService } from '../../core/api/ia.service';
import { ReponseAssistant } from '../../core/modeles';

const LONGUEUR_MAX = 500;

/**
 * Assistant IA documentaire : question en français, réponse fondée sur la documentation du projet. Deux modes :
 * « Réponse générée » (génération à partir des extraits) ou « Recherche documentaire (sans génération) » (phrases les
 * plus pertinentes surlignées, puis sources). Les sources sont dépliables et montrent l'extrait.
 */
@Component({
  selector: 'app-assistant-ia',
  standalone: true,
  template: `
    <section class="assistant" aria-label="Assistant IA">
      <h2>Assistant IA</h2>
      <form (submit)="$event.preventDefault(); poser()">
        <label>Votre question
          <textarea rows="2" [maxLength]="max" [value]="question()" (input)="question.set($any($event.target).value)"
                    placeholder="Ex. : que se passe-t-il quand la batterie passe sous 20 % ?"></textarea>
        </label>
        @if (choixPorteur()) {
          <label>Porteur concerné (facultatif)
            <input type="text" class="porteur" [value]="codeSaisi()" (input)="codeSaisi.set($any($event.target).value)"
                   maxlength="40" placeholder="ex. TN-SOU-001 : ses retours d'expérience passent en premier" />
          </label>
        }
        <button type="submit" class="bouton" [disabled]="enCours() || question().trim().length < 3">
          {{ enCours() ? 'Recherche…' : 'Poser la question' }}
        </button>
      </form>
      @if (erreur()) { <p role="alert" class="erreur">{{ erreur() }}</p> }
      @if (r(); as rep) {
        <div class="reponse" aria-live="polite">
          <span class="badge" [class.genere]="rep.mode === 'genere'" data-badge>
            {{ rep.mode === 'genere' ? 'Réponse générée' : 'Recherche documentaire (sans génération)' }}
          </span>
          @if (rep.mode === 'extraits' && rep.phrasesCles.length > 0) {
            <ul class="phrases">
              @for (ph of rep.phrasesCles; track ph) { <li><mark>{{ ph }}</mark></li> }
            </ul>
          } @else {
            <p class="texte">{{ rep.reponse }}</p>
          }
          @if (rep.sources.length > 0) {
            <h3>Sources</h3>
            <ul class="sources">
              @for (s of rep.sources; track s.fichier + s.section + s.extrait) {
                <li>
                  <details>
                    <summary>
                      <span class="origine" [class.retour]="s.origine === 'RETOUR_EXPERIENCE'" data-origine>{{ s.origine === 'RETOUR_EXPERIENCE' ? "Retour d'expérience" : 'Documentation' }}</span>
                      {{ s.fichier }} · {{ s.section }}
                    </summary>
                    <p class="extrait">@for (m of morceaux(s.extrait, rep.phrasesCles); track $index) {@if (m.surligne) {<mark>{{ m.texte }}</mark>} @else {<span>{{ m.texte }}</span>}}</p>
                  </details>
                </li>
              }
            </ul>
          }
        </div>
      }
      <p class="discret">Réponse fondée sur la documentation du projet ; à vérifier.</p>
    </section>
  `,
  styles: [`
    .assistant { margin: 16px 0; padding: 12px 16px; background: var(--surface); border: 1px solid var(--bordure); border-radius: 10px; }
    h2 { margin: 0 0 8px; font-size: 15px; }
    h3 { margin: 12px 0 4px; font-size: 13px; }
    label { display: flex; flex-direction: column; gap: 4px; font-size: 13px; width: 100%; }
    textarea { font: inherit; resize: vertical; }
    form { display: flex; flex-direction: column; gap: 8px; align-items: flex-start; }
    .reponse { margin-top: 12px; }
    .badge { display: inline-block; font-size: 12px; font-weight: 600; padding: 2px 10px; border-radius: 999px;
      border: 1px solid var(--bordure); color: var(--texte-discret); }
    .badge.genere { color: var(--accent); border-color: var(--accent); }
    .phrases { margin: 8px 0 0; padding-left: 20px; font-size: 14px; display: flex; flex-direction: column; gap: 6px; }
    .texte { margin: 8px 0 0; font-size: 14px; white-space: pre-line; }
    mark { background: rgba(245, 166, 35, .35); color: inherit; padding: 0 2px; border-radius: 3px; }
    .origine { display: inline-block; font-size: 11px; font-weight: 600; padding: 1px 8px; margin-right: 6px; border-radius: 999px;
      border: 1px solid var(--bordure); color: var(--texte-discret); }
    .origine.retour { color: var(--accent); border-color: var(--accent); }
    .sources { margin: 0; padding: 0; list-style: none; font-size: 13px; }
    .extrait { margin: 4px 0 8px; color: var(--texte-discret); white-space: pre-line; }
    .discret { color: var(--texte-discret); font-size: 12px; margin: 12px 0 0; }
    .erreur { color: #e5604d; }
  `],
})
export class AssistantIaComponent {
  /** Porteur concerné (fiche d'incident) : sa prédiction en direct est ajoutée au contexte côté serveur. */
  readonly codePorteur = input<string | undefined>(undefined);
  /** Affiche un champ de saisie du Porteur (page IA, hors fiche d'incident). */
  readonly choixPorteur = input(false);
  readonly codeSaisi = signal('');
  private readonly ia = inject(IaService);
  readonly max = LONGUEUR_MAX;
  readonly question = signal('');
  readonly r = signal<ReponseAssistant | null>(null);
  readonly enCours = signal(false);
  readonly erreur = signal<string | null>(null);

  poser(): void {
    const q = this.question().trim();
    if (q.length < 3 || this.enCours()) { return; }
    this.enCours.set(true);
    this.erreur.set(null);
    this.ia.interroger(q, this.codePorteur() || this.codeSaisi().trim() || undefined).subscribe({
      next: (rep) => { this.r.set(rep); this.enCours.set(false); },
      error: () => { this.r.set(null); this.erreur.set("L'assistant est momentanément indisponible."); this.enCours.set(false); },
    });
  }

  /** Découpe un extrait en morceaux, ceux qui contiennent une phrase clé étant surlignés. */
  morceaux(extrait: string, phrases: string[]): { texte: string; surligne: boolean }[] {
    const trouvees = phrases.map((p) => ({ p, i: extrait.indexOf(p) })).filter((x) => x.i >= 0).sort((a, b) => a.i - b.i);
    const sortie: { texte: string; surligne: boolean }[] = [];
    let curseur = 0;
    for (const { p, i } of trouvees) {
      if (i < curseur) { continue; }
      if (i > curseur) { sortie.push({ texte: extrait.slice(curseur, i), surligne: false }); }
      sortie.push({ texte: p, surligne: true });
      curseur = i + p.length;
    }
    if (curseur < extrait.length) { sortie.push({ texte: extrait.slice(curseur), surligne: false }); }
    return sortie;
  }
}
