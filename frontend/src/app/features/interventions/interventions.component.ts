import { Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { Observable } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import {
  COULEURS_PRIORITE,
  COULEURS_STATUT_INTERVENTION,
  DOMAINES_CONTROLE,
  DomaineControle,
  HistoriqueEquipement,
  trierEquipements,
  NouvelEquipement,
  Intervention,
  LIBELLES_DOMAINE_CONTROLE,
  LIBELLES_PRIORITE,
  LIBELLES_STATUT_INTERVENTION,
  PRIORITES,
  NatureIntervention,
  Priorite,
  STATUTS_INTERVENTION,
  StatutIntervention,
  Technicien,
} from '../../core/modeles';
import { InterventionsService, messageErreurIntervention } from '../../core/api/interventions.service';
import { PlanificateurTourneesComponent } from './planificateur-tournees.component';

/** Date du jour au format AAAA-MM-JJ, dans le fuseau du navigateur. */
export function aujourdhui(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/**
 * Interventions (BF7) : liste filtrable (statut, technicien, priorité) ; création, assignation et annulation pour
 * ADMIN et OPERATEUR. Le formulaire s'ouvre pré-rempli quand on arrive depuis une alerte, une commande échouée ou la
 * fiche d'un Porteur (paramètres d'URL porteur, alerte, commande, titre, description, priorite).
 */
@Component({
  selector: 'app-interventions',
  standalone: true,
  imports: [ReactiveFormsModule, DatePipe, PlanificateurTourneesComponent],
  templateUrl: './interventions.component.html',
  styleUrl: './interventions.component.css',
})
export class InterventionsComponent {
  private readonly api = inject(InterventionsService);
  private readonly fb = inject(NonNullableFormBuilder);
  readonly auth = inject(AuthService);

  readonly interventions = signal<Intervention[]>([]);
  readonly historiquesEquipements = signal<HistoriqueEquipement[]>([]);
  readonly inventaireOuvert = signal(false);
  readonly nouvelEquipement = signal<NouvelEquipement>({ porteurCode: '', domaine: 'ENERGIE', reference: '', numeroSerie: '' });
  readonly techniciens = signal<Technicien[]>([]);
  readonly charge = signal(false);
  readonly filtreStatut = signal<StatutIntervention | null>(null);
  readonly filtreTechnicien = signal<string | null>(null);
  readonly filtrePriorite = signal<Priorite | null>(null);
  readonly creationOuverte = signal(false);
  readonly tourneesOuvertes = signal(false);
  /** Liens d'origine de l'intervention en cours de création (affichés, non modifiables). */
  readonly origine = signal<{ alerteId: number | null; commandeId: number | null; incidentId: number | null }>({ alerteId: null, commandeId: null, incidentId: null });
  readonly annulation = signal<{ id: number; motif: string } | null>(null);
  readonly enCours = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);

  readonly peutGerer = computed(() => this.auth.permissions().gererInterventions);
  readonly statuts = STATUTS_INTERVENTION;
  readonly priorites = PRIORITES;
  readonly libellesStatut = LIBELLES_STATUT_INTERVENTION;
  readonly couleursStatut = COULEURS_STATUT_INTERVENTION;
  readonly libellesPriorite = LIBELLES_PRIORITE;
  readonly couleursPriorite = COULEURS_PRIORITE;
  readonly domainesControleDisponibles = DOMAINES_CONTROLE;
  readonly libellesDomaineControle = LIBELLES_DOMAINE_CONTROLE;
  readonly libellesResultatControle = {
    CONFORME: 'Conforme', A_SURVEILLER: 'À surveiller', REPARATION_NECESSAIRE: 'Réparation nécessaire',
  } as const;

  /** Techniciens proposés dans le filtre : ceux de l'annuaire (gestionnaires) ou ceux présents dans la liste. */
  readonly techniciensFiltre = computed<{ identifiant: string; nom: string }[]>(() => {
    if (this.techniciens().length > 0) {
      return this.techniciens();
    }
    const vus = new Map<string, string>();
    this.interventions().forEach((i) => i.technicien && vus.set(i.technicien, i.technicienNom ?? i.technicien));
    return [...vus].map(([identifiant, nom]) => ({ identifiant, nom }));
  });

  readonly form = this.fb.group({
    porteurCode: ['', [Validators.required, Validators.maxLength(32)]],
    titre: ['', [Validators.required, Validators.maxLength(120)]],
    description: ['', Validators.maxLength(2000)],
    priorite: ['NORMALE' as Priorite, Validators.required],
    technicien: [''],
    datePrevue: [aujourdhui(), Validators.required],
    nature: ['CORRECTIVE' as NatureIntervention, Validators.required],
    domainesControle: [[] as DomaineControle[]],
    remplacementPlanifie: [false],
  });

  constructor() {
    this.charger();
    if (this.peutGerer()) {
      this.api.techniciens().subscribe({
        next: (t) => this.techniciens.set(t),
        error: () => this.techniciens.set([]),
      });
      const q = inject(ActivatedRoute).snapshot.queryParamMap;
      const porteur = q.get('porteur');
      if (porteur) {
        this.ouvrirCreation({
          porteurCode: porteur,
          alerteId: nombre(q.get('alerte')),
          commandeId: nombre(q.get('commande')),
          incidentId: nombre(q.get('incident')),
          titre: q.get('titre') ?? '',
          description: q.get('description') ?? '',
          priorite: (PRIORITES as string[]).includes(q.get('priorite') ?? '') ? (q.get('priorite') as Priorite) : 'NORMALE',
          nature: q.get('nature') === 'PREVENTIVE' ? 'PREVENTIVE' : 'CORRECTIVE',
          domainesControle: DOMAINES_CONTROLE.filter((d) => d === q.get('domaine')),
        });
      }
    }
  }

  charger(): void {
    this.charge.set(false);
    this.api.lister({ statut: this.filtreStatut(), technicien: this.filtreTechnicien(), priorite: this.filtrePriorite() })
      .subscribe({
        next: (liste) => {
          this.interventions.set(liste);
          this.charge.set(true);
        },
        error: (e) => {
          this.erreur.set(messageErreurIntervention(e));
          this.charge.set(true);
        },
      });
    this.api.historiqueEquipements().subscribe({
      // Ce qui demande une action d'abord : une ligne « résolue » ne doit pas repousser une recommandation de remplacement.
      next: (historique) => this.historiquesEquipements.set(trierEquipements(historique)),
      error: () => this.historiquesEquipements.set([]),
    });
  }

  filtrer(filtre: 'statut' | 'technicien' | 'priorite', valeur: string): void {
    const v = valeur || null;
    if (filtre === 'statut') this.filtreStatut.set(v as StatutIntervention | null);
    if (filtre === 'technicien') this.filtreTechnicien.set(v);
    if (filtre === 'priorite') this.filtrePriorite.set(v as Priorite | null);
    this.charger();
  }

  ouvrirCreation(pre: {
    porteurCode?: string; alerteId?: number | null; commandeId?: number | null; incidentId?: number | null; titre?: string; description?: string;
    priorite?: Priorite; nature?: NatureIntervention; domainesControle?: DomaineControle[]; remplacementPlanifie?: boolean;
  } = {}): void {
    const lieeAUnProbleme = !!pre.alerteId || !!pre.commandeId || !!pre.incidentId;
    if (lieeAUnProbleme) this.form.controls.nature.disable({ emitEvent: false });
    else this.form.controls.nature.enable({ emitEvent: false });
    this.form.reset({
      porteurCode: pre.porteurCode ?? '', titre: pre.titre ?? '', description: pre.description ?? '',
      priorite: pre.priorite ?? 'NORMALE', technicien: '', datePrevue: aujourdhui(),
      nature: pre.nature ?? 'CORRECTIVE', domainesControle: pre.domainesControle ?? [],
      remplacementPlanifie: pre.remplacementPlanifie ?? false,
    });
    this.origine.set({ alerteId: pre.alerteId ?? null, commandeId: pre.commandeId ?? null, incidentId: pre.incidentId ?? null });
    this.erreur.set(null);
    this.creationOuverte.set(true);
  }

  creer(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    if (v.nature === 'PREVENTIVE' && v.domainesControle.length === 0) {
      this.erreur.set('Sélectionnez au moins un domaine à contrôler.');
      return;
    }
    const demande = {
      porteurCode: v.porteurCode.trim().toUpperCase(),
      alerteId: this.origine().alerteId,
      commandeId: this.origine().commandeId,
      ...(this.origine().incidentId ? { incidentId: this.origine().incidentId! } : {}),
      titre: v.titre.trim(),
      description: v.description.trim() || null,
      priorite: v.priorite,
      technicien: v.technicien || null,
      datePrevue: v.datePrevue,
      nature: v.nature,
      domainesControle: v.nature === 'PREVENTIVE' ? v.domainesControle : [],
      remplacementPlanifie: v.remplacementPlanifie,
    };
    this.executer(this.api.creer(demande), (i) => {
      this.creationOuverte.set(false);
      this.succes.set(`Intervention #${i.id} créée sur ${i.porteurCode}`
        + (i.technicienNom ? `, assignée à ${i.technicienNom}.` : ' (à assigner).'));
    });
  }

  changerDomaineControle(domaine: DomaineControle, coche: boolean): void {
    const domaines = new Set(this.form.controls.domainesControle.value);
    coche ? domaines.add(domaine) : domaines.delete(domaine);
    this.form.controls.domainesControle.setValue([...domaines]);
  }

  planifierRemplacement(e: HistoriqueEquipement): void {
    this.ouvrirCreation({
      porteurCode: e.porteurCode,
      titre: `Remplacement préventif · ${this.libellesDomaineControle[e.domaine]}`,
      description: `Remplacement recommandé après ${e.signalements} signalement(s) et ${e.reparationsNecessaires} réparation(s) nécessaire(s). Contrôler le nouvel équipement après sa pose.`,
      priorite: 'HAUTE', nature: 'PREVENTIVE', domainesControle: [e.domaine], remplacementPlanifie: true,
    });
  }

  libelleSuivi(e: HistoriqueEquipement): string {
    return ({ SUIVI_NORMAL: 'Suivi normal', A_TRAITER: 'À traiter', PLANIFIEE: 'Remplacement planifié',
      EN_COURS: 'Remplacement en cours', A_VERIFIER: 'Contrôle de suivi attendu', RESOLUE: 'Résolue',
      REOUVERTE: 'Défaut revenu · à traiter' } as const)[e.etatSuivi];
  }

  resultatControleAffiche(i: Intervention, domaine: DomaineControle): string {
    const resultat = i.resultatsControle?.[domaine];
    return resultat ? this.libellesResultatControle[resultat] : '—';
  }

  modifierEquipement(champ: keyof NouvelEquipement, valeur: string): void {
    this.nouvelEquipement.set({ ...this.nouvelEquipement(), [champ]: valeur } as NouvelEquipement);
  }

  enregistrerEquipement(): void {
    const e = this.nouvelEquipement();
    if (!e.porteurCode.trim() || !e.reference.trim() || !e.numeroSerie.trim()) {
      this.erreur.set('Renseignez le Porteur, la référence et le numéro de série.');
      return;
    }
    this.enCours.set(true);
    this.erreur.set(null);
    this.api.installerEquipement({ ...e, porteurCode: e.porteurCode.trim().toUpperCase(),
      reference: e.reference.trim(), numeroSerie: e.numeroSerie.trim() }).subscribe({
      next: () => {
        this.enCours.set(false);
        this.inventaireOuvert.set(false);
        this.nouvelEquipement.set({ porteurCode: '', domaine: 'ENERGIE', reference: '', numeroSerie: '' });
        this.succes.set('Équipement installé enregistré dans l’inventaire.');
        this.charger();
      },
      error: (e) => { this.enCours.set(false); this.erreur.set(messageErreurIntervention(e)); },
    });
  }

  assigner(i: Intervention, technicien: string): void {
    if (!technicien || technicien === i.technicien) {
      return;
    }
    this.executer(this.api.assigner(i.id, technicien),
      (r) => this.succes.set(`Intervention #${r.id} assignée à ${r.technicienNom}.`));
  }

  demanderAnnulation(i: Intervention): void {
    this.erreur.set(null);
    this.annulation.set({ id: i.id, motif: '' });
  }

  confirmerAnnulation(): void {
    const a = this.annulation();
    if (!a) {
      return;
    }
    this.executer(this.api.annuler(a.id, a.motif.trim() || null), (r) => {
      this.annulation.set(null);
      this.succes.set(`Intervention #${r.id} annulée.`);
    });
  }

  estOuverte(i: Intervention): boolean {
    return i.statut === 'PLANIFIEE' || i.statut === 'EN_COURS';
  }

  private executer(appel: Observable<Intervention>, apres: (i: Intervention) => void): void {
    this.enCours.set(true);
    this.erreur.set(null);
    this.succes.set(null);
    appel.subscribe({
      next: (i) => {
        this.enCours.set(false);
        apres(i);
        this.charger();
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(messageErreurIntervention(e));
      },
    });
  }
}

function nombre(valeur: string | null): number | null {
  const n = Number(valeur);
  return valeur && Number.isInteger(n) && n > 0 ? n : null;
}
