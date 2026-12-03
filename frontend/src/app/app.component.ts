import { Component, computed, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from './core/auth/auth.service';
import { pageAccueil, titreEspace } from './core/auth/permissions';
import { NotificationsComponent } from './features/alertes/notifications.component';
import { accorder } from './core/modeles';
import { AlertesService } from './core/api/alertes.service';
import { IncidentsService } from './core/api/incidents.service';
import { NotificationsIncidentsComponent } from './features/incidents/notifications-incidents.component';

/** Coquille de l'application : navigation selon le rôle, utilisateur connecté, compteur d'alertes et notifications. */
@Component({
  selector: 'app-root',
  standalone: true,
  imports: [RouterOutlet, RouterLink, RouterLinkActive, NotificationsComponent, NotificationsIncidentsComponent],
  templateUrl: './app.component.html',
  styleUrl: './app.component.css',
})
export class AppComponent {
  readonly auth = inject(AuthService);
  readonly alertes = inject(AlertesService);
  readonly incidents = inject(IncidentsService);
  readonly accorder = accorder;
  /** Grafana (supervision technique) : même hôte que l'application, port 3000 ; il demande son propre mot de passe. */
  readonly urlSupervisionTechnique = `${window.location.protocol}//${window.location.hostname}:3000`;
  /** La racine mène le technicien et la Direction à leur propre accueil : leur supervision est sous /supervision. */
  readonly lienSupervision = computed(() => (pageAccueil(this.auth.permissions()) ? '/supervision' : '/'));
  /** Responsable de filiale : menu réduit à son espace, ses rapports et ses interventions. */
  readonly responsable = computed(() => this.auth.permissions().espaceFiliale && !this.auth.permissions().lireSupervision);
  readonly titreEspace = computed(() => titreEspace(this.auth.utilisateur()?.filiale));

  constructor() {
    // Le temps réel tourne quelle que soit la page affichée (pas pour un profil sans accès aux alertes).
    if (this.auth.permissions().lireAlertes) {
      this.alertes.demarrer();
    }
    // Incidents (BF11) : liste, compteur d'en-tête et notifications d'escalade, tous les rôles métier.
    if (this.auth.permissions().lireIncidents) {
      this.incidents.demarrer();
    }
  }
}
