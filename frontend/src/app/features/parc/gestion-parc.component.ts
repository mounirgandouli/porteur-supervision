import { Component, computed, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { EMPTY, Observable, Subject, catchError, merge, switchMap, timer } from 'rxjs';
import { CarteComponent, PointCarte, Position } from '../../shared/carte.component';
import {
  COULEURS_STATUT_PARC,
  Deplacement,
  FicheParc,
  LIBELLES_STATUT_PARC,
  LIBELLES_TYPE,
  StatutParc,
  TypePorteur,
  VILLES,
  accorder,
} from '../../core/modeles';
import { AuthService } from '../../core/auth/auth.service';
import { ParcService, messageErreur } from '../../core/api/parc.service';

type Mode = 'consultation' | 'ajout' | 'modification' | 'deplacement' | 'maintenance' | 'retrait' | 'suppression';

const PERIODE_RAFRAICHISSEMENT_MS = 5000;
/** En deçà de cette distance d'un centre-ville connu, la ville est proposée automatiquement. */
const RAYON_VILLE_KM = 25;
const MOTIF_CODE = /^[A-Za-z0-9][A-Za-z0-9-]{2,31}$/;

/** Gestion du parc (BF2) : registre des Porteurs, ajout, modification, déplacement, maintenance, retrait. */
@Component({
  selector: 'app-gestion-parc',
  standalone: true,
  imports: [CarteComponent, ReactiveFormsModule, DatePipe, DecimalPipe],
  templateUrl: './gestion-parc.component.html',
  styleUrl: './gestion-parc.component.css',
})
export class GestionParcComponent {
  private readonly api = inject(ParcService);
  readonly auth = inject(AuthService);
  private readonly fb = inject(NonNullableFormBuilder);
  private readonly rafraichir = new Subject<void>();

  readonly fiches = signal<FicheParc[]>([]);
  readonly charge = signal(false);
  readonly inclureRetires = signal(false);
  readonly recherche = signal('');
  readonly selectionCode = signal<string | null>(null);
  readonly mode = signal<Mode>('consultation');
  readonly confirmation = signal(false);
  readonly deplacements = signal<Deplacement[]>([]);
  readonly positionChoisie = signal<Position | null>(null);
  readonly enCours = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly motDePasseMqtt = signal<string | null>(null);

  readonly accorder = accorder;
  readonly libellesStatut = LIBELLES_STATUT_PARC;
  readonly couleursStatut = COULEURS_STATUT_PARC;
  readonly libellesType = LIBELLES_TYPE;
  readonly types: TypePorteur[] = ['A', 'B', 'C', 'D'];
  readonly statuts: StatutParc[] = ['PLANIFIE', 'EN_SERVICE', 'EN_MAINTENANCE', 'RETIRE'];
  readonly villes = VILLES.map((v) => v.nom);

  readonly formAjout = this.fb.group({
    code: ['', [Validators.required, Validators.pattern(MOTIF_CODE)]],
    type: ['C' as TypePorteur, Validators.required],
    ville: ['', [Validators.required, Validators.maxLength(100)]],
    latitude: [null as number | null, [Validators.required, Validators.min(-90), Validators.max(90)]],
    longitude: [null as number | null, [Validators.required, Validators.min(-180), Validators.max(180)]],
    dateMiseEnServicePrevue: [aujourdhui(), Validators.required],
  });

  /** La position n'est modifiable (et exigée) que pour un Porteur PLANIFIE : voir ouvrirModification. */
  readonly formModification = this.fb.group({
    type: ['C' as TypePorteur, Validators.required],
    dateMiseEnServicePrevue: ['', Validators.required],
    ville: ['', [Validators.required, Validators.maxLength(100)]],
    latitude: [null as number | null, [Validators.required, Validators.min(-90), Validators.max(90)]],
    longitude: [null as number | null, [Validators.required, Validators.min(-180), Validators.max(180)]],
  });

  readonly formDeplacement = this.fb.group({
    ville: ['', [Validators.required, Validators.maxLength(100)]],
    latitude: [null as number | null, [Validators.required, Validators.min(-90), Validators.max(90)]],
    longitude: [null as number | null, [Validators.required, Validators.min(-180), Validators.max(180)]],
    motif: ['', [Validators.required, Validators.maxLength(500)]],
  });

  readonly formMotif = this.fb.group({
    motif: ['', [Validators.required, Validators.maxLength(500)]],
  });

  readonly selection = computed(() => this.fiches().find((f) => f.code === this.selectionCode()) ?? null);

  readonly fichesFiltrees = computed(() => {
    const texte = this.recherche().trim().toLowerCase();
    const liste = texte
      ? this.fiches().filter((f) => f.code.toLowerCase().includes(texte) || f.ville.toLowerCase().includes(texte))
      : this.fiches();
    return [...liste].sort((a, b) => a.code.localeCompare(b.code));
  });

  readonly compteParStatut = computed(() => {
    const comptes: Record<StatutParc, number> = { PLANIFIE: 0, EN_SERVICE: 0, EN_MAINTENANCE: 0, RETIRE: 0 };
    for (const f of this.fiches()) {
      comptes[f.statut]++;
    }
    return comptes;
  });

  readonly points = computed<PointCarte[]>(() =>
    this.fiches().map((f) => ({
      code: f.code,
      latitude: f.latitude,
      longitude: f.longitude,
      couleur: COULEURS_STATUT_PARC[f.statut],
      attenue: f.statut === 'RETIRE',
      infobulle: `<strong>${f.code}</strong><br>${f.ville} · type ${f.type}<br>${LIBELLES_STATUT_PARC[f.statut]}`,
    })),
  );

  /** Correction de position possible : modification d'un Porteur encore planifié. */
  readonly correctionPosition = computed(() => this.mode() === 'modification' && this.selection()?.statut === 'PLANIFIE');

  readonly choixPosition = computed(
    () => this.mode() === 'ajout' || this.mode() === 'deplacement' || this.correctionPosition(),
  );

  constructor() {
    merge(toObservable(this.inclureRetires), this.rafraichir)
      .pipe(
        switchMap(() =>
          timer(0, PERIODE_RAFRAICHISSEMENT_MS).pipe(
            switchMap(() =>
              this.api.lister(this.inclureRetires()).pipe(
                catchError((e) => {
                  this.erreur.set(messageErreur(e));
                  return EMPTY;
                }),
              ),
            ),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((fiches) => {
        this.fiches.set(fiches);
        this.charge.set(true);
        if (this.erreur() === 'Le service Parc ne répond pas (port 8083).') {
          this.erreur.set(null);
        }
      });

    // Le repère sur la carte suit aussi la saisie manuelle des coordonnées.
    merge(this.formAjout.valueChanges, this.formDeplacement.valueChanges, this.formModification.valueChanges)
      .pipe(takeUntilDestroyed())
      .subscribe(() => this.positionChoisie.set(this.positionDuFormulaire()));
  }

  choisir(code: string): void {
    if (this.choixPosition()) {
      return; // pendant une saisie de position, un clic sur un point ne change pas de Porteur
    }
    this.selectionCode.set(code);
    this.mode.set('consultation');
    this.confirmation.set(false);
    this.succes.set(null);
    this.motDePasseMqtt.set(null);
    this.chargerDeplacements(code);
  }

  positionCliquee(position: Position): void {
    const form = this.formAvecPosition();
    if (!form) {
      return;
    }
    const ville = form.controls.ville.value.trim() ? null : villeProche(position);
    form.patchValue({ ...position, ...(ville ? { ville } : {}) });
    form.controls.latitude.markAsTouched();
    form.controls.longitude.markAsTouched();
  }

  ouvrirAjout(): void {
    this.selectionCode.set(null);
    this.formAjout.reset({ type: 'C', dateMiseEnServicePrevue: aujourdhui() });
    this.basculer('ajout');
  }

  ouvrirModification(f: FicheParc): void {
    this.formModification.reset({
      type: f.type,
      dateMiseEnServicePrevue: f.dateMiseEnServicePrevue,
      ville: f.ville,
      latitude: f.latitude,
      longitude: f.longitude,
    });
    // Un Porteur installé ne se corrige plus : sa position ne bouge que par un déplacement.
    const position = [this.formModification.controls.ville, this.formModification.controls.latitude,
      this.formModification.controls.longitude];
    position.forEach((c) => (f.statut === 'PLANIFIE' ? c.enable() : c.disable()));
    this.basculer('modification');
  }

  ouvrirDeplacement(f: FicheParc): void {
    this.formDeplacement.reset({ ville: f.ville, latitude: f.latitude, longitude: f.longitude, motif: '' });
    this.basculer('deplacement');
  }

  ouvrirMotif(mode: 'maintenance' | 'retrait'): void {
    this.formMotif.reset({ motif: '' });
    this.basculer(mode);
  }

  ouvrirSuppression(): void {
    this.basculer('suppression');
    this.confirmation.set(true);
  }

  annuler(): void {
    this.mode.set('consultation');
    this.confirmation.set(false);
    this.positionChoisie.set(null);
    this.erreur.set(null);
  }

  enregistrerAjout(): void {
    if (this.refuserSiInvalide(this.formAjout)) {
      return;
    }
    const v = this.formAjout.getRawValue();
    const porteur = { ...v, code: v.code.trim().toUpperCase(), latitude: v.latitude!, longitude: v.longitude! };
    this.executer(this.api.ajouter(porteur), (fiche) => {
      this.motDePasseMqtt.set(fiche.motDePasseMqtt);
      this.selectionCode.set(fiche.code);
      this.deplacements.set([]);
      return `${fiche.code} ajouté au parc (planifié). Le simulateur le prendra en compte dans les 30 secondes.`;
    });
  }

  enregistrerModification(f: FicheParc): void {
    if (this.refuserSiInvalide(this.formModification)) {
      return;
    }
    const { type, dateMiseEnServicePrevue, ville, latitude, longitude } = this.formModification.getRawValue();
    const modification = f.statut === 'PLANIFIE'
      ? { type, dateMiseEnServicePrevue, ville, latitude: latitude!, longitude: longitude! }
      : { type, dateMiseEnServicePrevue };
    this.executer(this.api.modifier(f.code, modification), () => `${f.code} modifié.`);
  }

  enregistrerDeplacement(f: FicheParc): void {
    if (this.refuserSiInvalide(this.formDeplacement)) {
      return;
    }
    const v = this.formDeplacement.getRawValue();
    this.executer(this.api.deplacer(f.code, { ...v, latitude: v.latitude!, longitude: v.longitude! }), (d) => {
      this.chargerDeplacements(f.code);
      return `${f.code} déplacé de ${d.ancienneVille} à ${d.nouvelleVille}.`;
    });
  }

  /** Premier clic : vérification puis demande de confirmation ; second clic : envoi. */
  demanderConfirmation(): void {
    if (!this.refuserSiInvalide(this.formMotif)) {
      this.confirmation.set(true);
    }
  }

  confirmerMaintenance(f: FicheParc): void {
    this.executer(this.api.mettreEnMaintenance(f.code, this.formMotif.getRawValue().motif),
      () => `${f.code} est en maintenance.`);
  }

  terminerMaintenance(f: FicheParc): void {
    this.executer(this.api.terminerMaintenance(f.code), () => `${f.code} est de nouveau en service.`);
  }

  confirmerRetrait(f: FicheParc): void {
    this.executer(this.api.retirer(f.code, this.formMotif.getRawValue().motif), () => {
      this.inclureRetires.set(true);
      return `${f.code} est retiré du parc et archivé. Sa télémétrie sera désormais rejetée.`;
    });
  }

  confirmerSuppression(f: FicheParc): void {
    this.executer(this.api.supprimer(f.code), () => {
      this.selectionCode.set(null);
      return `${f.code} a été supprimé définitivement.`;
    });
  }

  invalide(controle: { invalid: boolean; touched: boolean }): boolean {
    return controle.invalid && controle.touched;
  }

  private basculer(mode: Mode): void {
    this.mode.set(mode);
    this.confirmation.set(false);
    this.erreur.set(null);
    this.succes.set(null);
    this.motDePasseMqtt.set(null);
    this.positionChoisie.set(this.positionDuFormulaire());
  }

  private refuserSiInvalide(form: { invalid: boolean; markAllAsTouched(): void }): boolean {
    if (form.invalid) {
      form.markAllAsTouched();
      return true;
    }
    return false;
  }

  private executer<T>(appel: Observable<T>, succes: (resultat: T) => string): void {
    this.enCours.set(true);
    this.erreur.set(null);
    appel.subscribe({
      next: (resultat) => {
        this.succes.set(succes(resultat));
        this.enCours.set(false);
        this.annulerSaufMessage();
        this.rafraichir.next();
      },
      error: (e) => {
        this.erreur.set(messageErreur(e));
        this.enCours.set(false);
        this.confirmation.set(false);
      },
    });
  }

  private annulerSaufMessage(): void {
    this.mode.set('consultation');
    this.confirmation.set(false);
    this.positionChoisie.set(null);
  }

  private chargerDeplacements(code: string): void {
    this.api.deplacements(code).pipe(catchError(() => EMPTY)).subscribe((d) => {
      if (this.selectionCode() === code) {
        this.deplacements.set(d);
      }
    });
  }

  private formAvecPosition() {
    switch (this.mode()) {
      case 'ajout':
        return this.formAjout;
      case 'deplacement':
        return this.formDeplacement;
      case 'modification':
        return this.correctionPosition() ? this.formModification : null;
      default:
        return null;
    }
  }

  private positionDuFormulaire(): Position | null {
    const form = this.formAvecPosition();
    if (!form) {
      return null;
    }
    const { latitude, longitude } = form.getRawValue();
    return latitude != null && longitude != null && form.controls.latitude.valid && form.controls.longitude.valid
      ? { latitude, longitude }
      : null;
  }
}

function aujourdhui(): string {
  const d = new Date();
  const mois = String(d.getMonth() + 1).padStart(2, '0');
  const jour = String(d.getDate()).padStart(2, '0');
  return `${d.getFullYear()}-${mois}-${jour}`;
}

/** Ville connue la plus proche du point cliqué, si elle est à moins de RAYON_VILLE_KM. */
function villeProche(p: Position): string | null {
  let meilleure: { nom: string; km: number } | null = null;
  for (const v of VILLES) {
    const km = distanceKm(p, v);
    if (!meilleure || km < meilleure.km) {
      meilleure = { nom: v.nom, km };
    }
  }
  return meilleure && meilleure.km <= RAYON_VILLE_KM ? meilleure.nom : null;
}

function distanceKm(a: Position, b: Position): number {
  const rad = Math.PI / 180;
  const dLat = (b.latitude - a.latitude) * rad;
  const dLng = (b.longitude - a.longitude) * rad;
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(a.latitude * rad) * Math.cos(b.latitude * rad) * Math.sin(dLng / 2) ** 2;
  return 2 * 6371 * Math.asin(Math.sqrt(h));
}
