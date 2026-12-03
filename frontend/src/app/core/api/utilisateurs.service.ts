import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { Role } from '../auth/permissions';

export type Filiale = 'TPUB' | 'AEROLINK' | 'ANEO' | 'SPH_AIR' | 'AXGEN' | 'TPOT' | 'TDC';
export const FILIALES: Filiale[] = ['TPUB', 'AEROLINK', 'ANEO', 'SPH_AIR', 'AXGEN', 'TPOT', 'TDC'];

export interface Utilisateur {
  id: string;
  identifiant: string;
  prenom: string;
  nom: string;
  email: string;
  actif: boolean;
  /** null : compte sans rôle métier (créé à la main dans Keycloak). */
  role: Role | null;
  filiale: Filiale | null;
  creeLe: string | null;
}

export interface NouvelUtilisateur {
  identifiant: string;
  prenom: string;
  nom: string;
  email: string;
  role: Role;
  filiale: Filiale | null;
}

/** Renvoyé une seule fois, à la création et à la réinitialisation. */
export interface MotDePasseTemporaire {
  utilisateur: Utilisateur;
  motDePasseTemporaire: string;
}

/** Gestion des comptes (ADMIN) : service Utilisateurs via la gateway, qui passe par l'API d'administration de Keycloak. */
@Injectable({ providedIn: 'root' })
export class UtilisateursService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/utilisateurs';

  lister(): Observable<Utilisateur[]> {
    return this.http.get<Utilisateur[]>(this.base);
  }

  creer(demande: NouvelUtilisateur): Observable<MotDePasseTemporaire> {
    return this.http.post<MotDePasseTemporaire>(this.base, demande);
  }

  modifierRole(id: string, role: Role, filiale: Filiale | null): Observable<Utilisateur> {
    return this.http.put<Utilisateur>(`${this.base}/${encodeURIComponent(id)}`, { role, filiale });
  }

  desactiver(id: string): Observable<Utilisateur> {
    return this.http.post<Utilisateur>(`${this.base}/${encodeURIComponent(id)}/desactiver`, null);
  }

  reactiver(id: string): Observable<Utilisateur> {
    return this.http.post<Utilisateur>(`${this.base}/${encodeURIComponent(id)}/reactiver`, null);
  }

  reinitialiserMotDePasse(id: string): Observable<MotDePasseTemporaire> {
    return this.http.post<MotDePasseTemporaire>(`${this.base}/${encodeURIComponent(id)}/mot-de-passe-temporaire`, null);
  }
}
