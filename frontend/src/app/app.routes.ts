import { Routes } from '@angular/router';
import { accueilSelonRole, exigerPermission } from './core/guards/permission.guard';
import { InterventionsComponent } from './features/interventions/interventions.component';
import { RapportsComponent } from './features/rapports/rapports.component';
import { EspaceComponent } from './features/espace/espace.component';
import { MesRapportsComponent } from './features/espace/mes-rapports.component';
import { MesInterventionsComponent } from './features/interventions/mes-interventions.component';
import { GestionParcComponent } from './features/parc/gestion-parc.component';
import { ReglesComponent } from './features/regles/regles.component';
import { TableauDeBordComponent } from './features/supervision/tableau-de-bord.component';
import { UtilisateursComponent } from './features/utilisateurs/utilisateurs.component';
import { IaComponent } from './features/ia/ia.component';
import { StockComponent } from './features/stock/stock.component';
import { BaseConnaissancesComponent } from './features/ia/base-connaissances.component';
import { IncidentsComponent } from './features/incidents/incidents.component';
import { IncidentDetailComponent } from './features/incidents/incident-detail.component';
import { CampagnesComponent } from './features/campagnes/campagnes.component';
import { AnnonceursComponent } from './features/campagnes/annonceurs.component';
import { CampagneDetailComponent } from './features/campagnes/campagne-detail.component';

export const routes: Routes = [
  { path: '', component: TableauDeBordComponent, title: 'Supervision des Porteurs', canActivate: [accueilSelonRole] },
  {
    path: 'supervision',
    component: TableauDeBordComponent,
    title: 'Supervision des Porteurs',
    canActivate: [exigerPermission('lireSupervision')],
  },
  { path: 'mon-espace', component: EspaceComponent, title: 'Mon espace', canActivate: [exigerPermission('espaceFiliale')] },
  {
    path: 'mes-rapports',
    component: MesRapportsComponent,
    title: 'Mes rapports',
    canActivate: [exigerPermission('espaceFiliale')],
  },
  {
    path: 'tableau-de-bord',
    component: RapportsComponent,
    title: 'Tableau de bord',
    canActivate: [exigerPermission('lireRapports')],
  },
  {
    path: 'interventions',
    component: InterventionsComponent,
    title: 'Interventions',
    canActivate: [exigerPermission('lireInterventions')],
  },
  { path: 'incidents', component: IncidentsComponent, title: 'Incidents', canActivate: [exigerPermission('lireIncidents')] },
  {
    path: 'incidents/:id',
    component: IncidentDetailComponent,
    title: 'Incident',
    canActivate: [exigerPermission('lireIncidents')],
  },
  {
    path: 'mes-interventions',
    component: MesInterventionsComponent,
    title: 'Mes interventions',
    canActivate: [exigerPermission('realiserInterventions')],
  },
  { path: 'parc', component: GestionParcComponent, title: 'Gestion du parc', canActivate: [exigerPermission('lireParc')] },
  { path: 'regles', component: ReglesComponent, title: "Règles d'alerte", canActivate: [exigerPermission('lireRegles')] },
  {
    path: 'utilisateurs',
    component: UtilisateursComponent,
    title: 'Utilisateurs',
    canActivate: [exigerPermission('gererUtilisateurs')],
  },
  { path: 'campagnes', component: CampagnesComponent, title: 'Campagnes', canActivate: [exigerPermission('lireCampagnes')] },
  {
    path: 'campagnes/annonceurs',
    component: AnnonceursComponent,
    title: 'Annonceurs',
    canActivate: [exigerPermission('lireCampagnes')],
  },
  {
    path: 'campagnes/nouvelle',
    component: CampagneDetailComponent,
    title: 'Nouvelle campagne',
    canActivate: [exigerPermission('gererCampagnes')],
  },
  {
    path: 'campagnes/:id',
    component: CampagneDetailComponent,
    title: 'Campagne',
    canActivate: [exigerPermission('lireCampagnes')],
  },
  { path: 'stock', component: StockComponent, title: 'Stock des pièces', canActivate: [exigerPermission('lireStock')] },
  { path: 'ia', component: IaComponent, title: 'IA prédictive', canActivate: [exigerPermission('gererIA')] },
  { path: 'base-connaissances', component: BaseConnaissancesComponent, title: 'Base de connaissances', canActivate: [exigerPermission('gererIA')] },
  { path: '**', redirectTo: '' },
];
