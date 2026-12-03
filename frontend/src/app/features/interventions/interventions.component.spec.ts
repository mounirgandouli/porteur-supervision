import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { authDeTest } from '../../core/auth/auth.testing';
import { Role } from '../../core/auth/permissions';
import { depuisAlerte, depuisCommande, HistoriqueEquipement } from '../../core/modeles';
import { InterventionsService } from '../../core/api/interventions.service';
import { intervention, interventionsDeTest } from '../../core/api/interventions.testing';
import { InterventionsComponent, aujourdhui } from './interventions.component';

describe('InterventionsComponent', () => {
  let api: ReturnType<typeof interventionsDeTest>;

  function creer(roles: Role[] = ['OPERATEUR'], parametres: Record<string, string> = {}, historique: HistoriqueEquipement[] = []) {
    api = interventionsDeTest([
      intervention(1, { statut: 'PLANIFIEE', technicien: null, technicienNom: null }),
      intervention(2, { statut: 'TERMINEE', rapport: 'Module batterie remplacé' }),
    ], historique);
    TestBed.configureTestingModule({
      imports: [InterventionsComponent],
      providers: [
        { provide: InterventionsService, useValue: api },
        { provide: AuthService, useValue: authDeTest(roles) },
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(parametres) } } },
      ],
    });
    const fixture = TestBed.createComponent(InterventionsComponent);
    fixture.detectChanges();
    return fixture;
  }

  const bouton = (e: HTMLElement, texte: string) =>
    Array.from(e.querySelectorAll<HTMLButtonElement>('button')).find((b) => b.textContent?.trim() === texte)!;
  const champ = <T extends HTMLElement>(e: HTMLElement, nom: string) => e.querySelector<T>(`[formcontrolname="${nom}"]`)!;

  it('ouvre le formulaire pré-rempli depuis une commande échouée et crée l’intervention', () => {
    const pre = depuisCommande({
      id: 8, porteurCode: 'TN-BIZ-001', type: 'REDEMARRER_COEUR', parametres: { coeur: 'ECRAN' }, statut: 'ECHOUEE',
      message: 'Redémarrage sans effet : batterie défectueuse',
    });
    const fixture = creer(['OPERATEUR'], Object.fromEntries(Object.entries(pre).map(([k, v]) => [k, String(v)])));
    const e: HTMLElement = fixture.nativeElement;
    expect(e.querySelector('.creation')).not.toBeNull();
    expect(e.querySelector('.origine')?.textContent).toContain('commande #8');
    expect(champ<HTMLInputElement>(e, 'porteurCode').value).toBe('TN-BIZ-001');
    expect(champ<HTMLInputElement>(e, 'titre').value).toBe("Redémarrer l'écran : échec");
    expect(champ<HTMLTextAreaElement>(e, 'description').value).toContain('batterie défectueuse');

    const technicien = champ<HTMLSelectElement>(e, 'technicien');
    technicien.value = 'technicien';
    technicien.dispatchEvent(new Event('change'));
    bouton(e, "Créer l'intervention").click();
    fixture.detectChanges();

    expect(api.crees).toEqual([{
      porteurCode: 'TN-BIZ-001', alerteId: null, commandeId: 8, titre: "Redémarrer l'écran : échec",
      description: pre.description, priorite: 'HAUTE', technicien: 'technicien', datePrevue: aujourdhui(),
      nature: 'CORRECTIVE', domainesControle: [],
      remplacementPlanifie: false,
    }]);
    expect(e.querySelector('.bandeau.succes')?.textContent).toContain('Intervention #99 créée sur TN-BIZ-001');
  });

  it("la description reprend le message de la commande sans le répéter", () => {
    const pre = depuisCommande({
      id: 9, porteurCode: 'TN-KAI-001', type: 'REDEMARRER_COEUR', parametres: { coeur: 'ROUTEUR' }, statut: 'ECHOUEE',
      message: 'Redémarrage sans effet : batterie défectueuse, intervention sur site nécessaire',
    });
    expect(pre.description).toBe('Commande #9 « Redémarrer le routeur » échouée : '
      + 'Redémarrage sans effet : batterie défectueuse, intervention sur site nécessaire.');
    expect(pre.description!.toLowerCase().match(/intervention sur site/g)).toHaveLength(1);
  });

  it("depuis une alerte : Porteur, alerte, message et priorité selon la sévérité", () => {
    const pre = depuisAlerte({ id: 41, porteurCode: 'TN-SOU-001', message: 'Batterie faible : 15 %', severite: 'MAJEURE' });
    const fixture = creer(['ADMIN'], Object.fromEntries(Object.entries(pre).map(([k, v]) => [k, String(v)])));
    const e: HTMLElement = fixture.nativeElement;
    expect(champ<HTMLSelectElement>(e, 'priorite').value).toBe('HAUTE');
    bouton(e, "Créer l'intervention").click();
    expect(api.crees[0]).toMatchObject({ porteurCode: 'TN-SOU-001', alerteId: 41, titre: 'Batterie faible : 15 %', technicien: null });
  });

  it('assigne une intervention planifiée et demande confirmation pour annuler', () => {
    const fixture = creer();
    const e: HTMLElement = fixture.nativeElement;
    const assignation = e.querySelector<HTMLSelectElement>('select.assignation')!;
    assignation.value = 'amel.tech';
    assignation.dispatchEvent(new Event('change'));
    expect(api.appels).toEqual(['assigner 1 amel.tech']);

    bouton(e, 'Annuler').click();
    fixture.detectChanges();
    expect(api.appels).toHaveLength(1);
    const motif = e.querySelector<HTMLInputElement>('.confirmation input')!;
    motif.value = 'Doublon';
    motif.dispatchEvent(new Event('input'));
    bouton(e, "Confirmer l'annulation").click();
    expect(api.appels[1]).toBe('annuler 1 Doublon');
  });

  it('les filtres sont transmis au service', () => {
    const fixture = creer();
    const selects = (fixture.nativeElement as HTMLElement).querySelectorAll<HTMLSelectElement>('.filtres select');
    selects[0].value = 'EN_COURS';
    selects[0].dispatchEvent(new Event('change'));
    selects[2].value = 'URGENTE';
    selects[2].dispatchEvent(new Event('change'));
    expect(api.filtres.at(-1)).toEqual({ statut: 'EN_COURS', technicien: null, priorite: 'URGENTE' });
  });

  it('affiche la pièce, l’historique et la recommandation même si des champs sont absents', () => {
    const fixture = creer(['OPERATEUR'], {}, [{
      porteurCode: 'TN-SOU-001', domaine: 'ECRAN', referenceInstallee: null, numeroSerieInstalle: null,
      dateInstallation: null, signalements: 8, reparationsNecessaires: 1, dernierSignalement: null,
      remplacementRecommande: true, recommandation: '', etatSuivi: 'A_TRAITER', interventionSuiviId: null, historique: [],
    }]);
    const ligne = fixture.nativeElement.querySelector('[aria-label="Historique des équipements"] tbody tr') as HTMLElement;
    const texte = ligne.textContent!;
    expect(texte).toContain('Non renseignée');
    expect(texte).toContain('8 signalement(s)');
    expect(texte).toContain('Aucun événement enregistré');
    expect(texte).toContain('Remplacement recommandé');
    expect(texte).toContain('Planifier une intervention de remplacement');
  });

  const ligneEquipement = (domaine: 'ECRAN' | 'RESEAU' | 'ENERGIE', surcharge: Record<string, unknown>) => ({
    porteurCode: 'TN-SOU-001', domaine, referenceInstallee: 'REF-' + domaine, numeroSerieInstalle: 'SN-' + domaine,
    dateInstallation: '2026-11-02T02:10:13Z', signalements: 0, reparationsNecessaires: 0, dernierSignalement: null,
    remplacementRecommande: false, recommandation: '', etatSuivi: 'SUIVI_NORMAL', interventionSuiviId: null,
    inventorie: true, historique: [], ...surcharge,
  }) as never;

  /**
   * Recette (test 6) : plusieurs équipements dont un sans défaut, des historiques NON vides — dont une « installation
   * initiale » sans numéro d'intervention. Un `track h.interventionId ?? …` dans la boucle de l'historique faisait lever
   * « tmp_2_0 is not defined » au premier historique non vide : le rendu s'arrêtait, la fin de la ligne et toutes les
   * lignes suivantes restaient vides. Les tests précédents n'utilisaient que des historiques vides.
   */
  it('affiche toutes les lignes et leur historique, même avec une installation initiale sans numéro d’intervention', () => {
    const evenement = (surcharge: Record<string, unknown>) => ({
      interventionId: null, date: '2026-11-02T01:28:04.668082Z', action: 'INSTALLATION_INITIALE', resultat: null, rapport: null,
      referencePiece: null, numeroSerie: null, referencePrecedente: null, numeroSeriePrecedent: null, ...surcharge,
    });
    const fixture = creer(['OPERATEUR'], {}, [
      ligneEquipement('ECRAN', {
        referenceInstallee: 'ECR-TPOT-25', numeroSerieInstalle: 'SN-ECR-2026-0042', dateInstallation: '2026-11-02T02:10:13Z',
        signalements: 2, reparationsNecessaires: 2, remplacementRecommande: true, etatSuivi: 'REOUVERTE', interventionSuiviId: 26,
        recommandation: 'Le défaut est revenu après le remplacement (intervention n° 26) : recommandation rouverte.',
        historique: [
          evenement({ interventionId: 26, date: '2026-11-04T02:31:52Z', action: 'CONTROLE', resultat: 'REPARATION_NECESSAIRE' }),
          evenement({ interventionId: 15, date: '2026-11-02T02:10:13Z', action: 'REMPLACEMENT', resultat: 'REPARATION_NECESSAIRE',
            referencePiece: 'ECR-TPOT-25', numeroSerie: 'SN-ECR-2026-0042', referencePrecedente: 'ECR-TPOT-24', numeroSeriePrecedent: 'SN-ECR-2026-0001' }),
          evenement({ referencePiece: 'ECR-TPOT-24', numeroSerie: 'SN-ECR-2026-0001' }),
        ],
      }),
      ligneEquipement('ENERGIE', {
        inventorie: false, referenceInstallee: null, numeroSerieInstalle: null, dateInstallation: null, signalements: 1,
        reparationsNecessaires: 1, recommandation: 'Équipement non inventorié : aucune pièce n’a été enregistrée.',
        historique: [evenement({ interventionId: 21, date: '2026-11-04T02:30:00Z', action: 'CONTROLE', resultat: 'REPARATION_NECESSAIRE' })],
      }),
      ligneEquipement('RESEAU', {
        referenceInstallee: 'ROU-TPOT-02', numeroSerieInstalle: 'SN-ROU-2026-0043', etatSuivi: 'RESOLUE', interventionSuiviId: 19,
        recommandation: 'Contrôle de suivi conforme (intervention n° 19) : recommandation résolue.',
        historique: [evenement({ interventionId: 19, date: '2026-11-02T16:24:20Z', action: 'CONTROLE', resultat: 'CONFORME' })],
      }),
      // équipement sans aucun défaut, avec seulement son installation initiale (le cas du test 6 : TN-TUN-002 · Réseau)
      { ...ligneEquipement('RESEAU', { referenceInstallee: 'ROU-RECETTE-01', numeroSerieInstalle: 'SN-ROU-REC-0001',
        recommandation: 'Pièce actuellement installée, référence et numéro de série suivis.',
        historique: [evenement({ referencePiece: 'ROU-RECETTE-01', numeroSerie: 'SN-ROU-REC-0001' })] }) as object, porteurCode: 'TN-TUN-002' } as never,
    ]);
    const element = fixture.nativeElement as HTMLElement;
    const lignes = Array.from(element.querySelectorAll('[aria-label="Historique des équipements"] tbody tr')) as HTMLElement[];
    expect(lignes).toHaveLength(4);
    for (const ligne of lignes) {
      const cellules = Array.from(ligne.querySelectorAll('td')).map((td) => (td.textContent ?? '').replace(/\s+/g, ' ').trim());
      expect(cellules).toHaveLength(7);
      cellules.forEach((texte, i) => expect(`colonne ${i}: ${texte}`).not.toBe(`colonne ${i}: `));   // aucune cellule vide
    }
    const textes = lignes.map((l) => l.textContent!.replace(/\s+/g, ' '));
    expect(textes[0]).toContain('TN-SOU-001');
    expect(textes[0]).toContain('Écran');
    expect(textes[0]).toContain('#26 · 04/11/26 · Réparation nécessaire');
    expect(textes[0]).toContain('pièce ECR-TPOT-25 (SN-ECR-2026-0042) ← ancienne pièce ECR-TPOT-24 (SN-ECR-2026-0001)');
    expect(textes[0]).toContain('Installation initiale');
    expect(textes[0]).toContain('Défaut revenu · à traiter');
    expect(textes[0]).toContain('Remplacement recommandé.');
    const tunis = textes.find((t) => t.includes('TN-TUN-002'))!;
    expect(tunis).toContain('ROU-RECETTE-01 · série SN-ROU-REC-0001');
    expect(tunis).toContain('0 signalement(s), 0 réparation(s) nécessaire(s)');
    expect(tunis).toContain('Suivi normal');
    expect(tunis).toContain('Installation initiale');
  });

  it('met en premier ce qui demande une action : une ligne résolue ne repousse pas la recommandation de remplacement', () => {
    // Cas de recette : Réseau résolu, Écran avec deux réparations depuis la pose, Énergie jamais inventoriée.
    const fixture = creer(['OPERATEUR'], {}, [
      ligneEquipement('RESEAU', { etatSuivi: 'RESOLUE', recommandation: 'Contrôle de suivi conforme (intervention n° 19) : recommandation résolue.' }),
      ligneEquipement('ENERGIE', { inventorie: false, referenceInstallee: null, numeroSerieInstalle: null, dateInstallation: null,
        signalements: 1, reparationsNecessaires: 1, recommandation: 'Équipement non inventorié : aucune pièce n\'a été enregistrée.' }),
      ligneEquipement('ECRAN', { signalements: 2, reparationsNecessaires: 2, remplacementRecommande: true, etatSuivi: 'REOUVERTE',
        interventionSuiviId: 26, recommandation: 'Le défaut est revenu après le remplacement (intervention n° 26) : recommandation rouverte.' }),
    ]);
    const lignes = Array.from((fixture.nativeElement as HTMLElement)
      .querySelectorAll('[aria-label="Historique des équipements"] tbody tr')) as HTMLElement[];
    expect(lignes).toHaveLength(3);
    expect(lignes[0].textContent).toContain('Écran');
    expect(lignes[0].textContent).toContain('Remplacement recommandé');
    expect(lignes[0].textContent).toContain('2 réparation(s) nécessaire(s)');
    expect(lignes[0].textContent).toContain('Planifier le remplacement');
    expect(lignes[1].textContent).toContain('Énergie');
    expect(lignes[2].textContent).toContain('Réseau');
    expect(lignes[2].textContent).toContain('Résolue');
  });

  it('signale un équipement non inventorié au lieu de le présenter comme une pièce suivie', () => {
    const fixture = creer(['OPERATEUR'], {}, [
      ligneEquipement('ENERGIE', { inventorie: false, referenceInstallee: null, numeroSerieInstalle: null, dateInstallation: null,
        signalements: 1, reparationsNecessaires: 1, recommandation: 'Équipement non inventorié : aucune pièce n\'a été enregistrée.' }),
    ]);
    const ligne = (fixture.nativeElement as HTMLElement).querySelector('[aria-label="Historique des équipements"] tbody tr') as HTMLElement;
    expect(ligne.querySelector('.statut.alerte')?.textContent).toContain('Non inventorié');
    expect(ligne.textContent).toContain('aucune pièce enregistrée');
    expect(ligne.textContent).toContain('1 réparation(s) nécessaire(s)');
    expect(ligne.textContent).not.toContain('Non renseignée');
  });

  it('affiche simultanément les équipements Écran et Réseau et actualise leur suivi', () => {
    const fixture = creer(['OPERATEUR'], {}, [
      { porteurCode: 'TN-SOU-001', domaine: 'ECRAN', referenceInstallee: 'ECR-TPOT-25', numeroSerieInstalle: 'SN-ECR-25',
        dateInstallation: null, signalements: 0, reparationsNecessaires: 0, dernierSignalement: null,
        remplacementRecommande: false, recommandation: '', etatSuivi: 'A_VERIFIER', interventionSuiviId: 15, historique: [] },
      { porteurCode: 'TN-SOU-001', domaine: 'RESEAU', referenceInstallee: 'ROU-TPOT-02', numeroSerieInstalle: 'SN-ROU-2026-0043',
        dateInstallation: null, signalements: 0, reparationsNecessaires: 0, dernierSignalement: null,
        remplacementRecommande: false, recommandation: '', etatSuivi: 'RESOLUE', interventionSuiviId: 19, historique: [] },
    ]);
    const e = fixture.nativeElement as HTMLElement;
    const lignes = Array.from(e.querySelectorAll('[aria-label="Historique des équipements"] tbody tr'));
    expect(lignes).toHaveLength(2);
    expect(e.textContent).toContain('ROU-TPOT-02');
    expect(e.textContent).toContain('Résolue');
    expect(api.appelsHistorique).toBe(1);
    bouton(e, 'Actualiser').click();
    expect(api.appelsHistorique).toBe(2);
  });

  it('prépare une intervention préventive liée au remplacement recommandé', () => {
    const fixture = creer(['OPERATEUR'], {}, [{
      porteurCode: 'TN-SOU-001', domaine: 'ECRAN', referenceInstallee: 'ECR-1', numeroSerieInstalle: 'SN-1',
      dateInstallation: null, signalements: 3, reparationsNecessaires: 2, dernierSignalement: null,
      remplacementRecommande: true, recommandation: '', etatSuivi: 'A_TRAITER', interventionSuiviId: null, historique: [],
    }]);
    const e = fixture.nativeElement as HTMLElement;
    bouton(e, 'Planifier le remplacement').click();
    fixture.detectChanges();
    expect(champ<HTMLSelectElement>(e, 'nature').value).toBe('PREVENTIVE');
    expect(champ<HTMLInputElement>(e, 'porteurCode').value).toBe('TN-SOU-001');
    expect(champ<HTMLInputElement>(e, 'remplacementPlanifie').checked).toBe(true);
  });

  it('en lecture seule pour la direction et les responsables : ni création, ni assignation, ni annulation', () => {
    for (const role of ['DIRECTION', 'RESPONSABLE_FILIALE'] as Role[]) {
      TestBed.resetTestingModule();
      const e: HTMLElement = creer([role], { porteur: 'TN-SOU-001' }).nativeElement;
      expect(e.querySelector('.creation')).toBeNull();
      expect(e.textContent).not.toContain('Nouvelle intervention');
      expect(e.querySelector('select.assignation')).toBeNull();
      expect(e.querySelector('tbody')?.textContent).toContain('Module batterie remplacé');
      expect(bouton(e, 'Annuler')).toBeUndefined();
    }
  });
});
