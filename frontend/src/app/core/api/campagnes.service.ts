import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import {
  Annonceur,
  ApercuCampagne,
  Campagne,
  ConflitCampagne,
  DemandeAnnonceur,
  DemandeCampagne,
  ResultatsCampagne,
  StatutCampagne,
} from '../modeles';
import { enregistrer } from './rapports.service';

export interface FiltresCampagnes {
  statut?: StatutCampagne | null;
  annonceur?: number | null;
  ville?: string | null;
}

/** Annonceurs et campagnes d'affichage TPUB (BF12) via la gateway. Les droits sont vérifiés par le service. */
@Injectable({ providedIn: 'root' })
export class CampagnesService {
  private readonly http = inject(HttpClient);

  annonceurs(): Observable<Annonceur[]> {
    return this.http.get<Annonceur[]>('/api/annonceurs');
  }

  creerAnnonceur(demande: DemandeAnnonceur): Observable<Annonceur> {
    return this.http.post<Annonceur>('/api/annonceurs', demande);
  }

  modifierAnnonceur(id: number, demande: DemandeAnnonceur): Observable<Annonceur> {
    return this.http.put<Annonceur>(`/api/annonceurs/${id}`, demande);
  }

  campagnes(filtres: FiltresCampagnes = {}): Observable<Campagne[]> {
    let p = new HttpParams();
    if (filtres.statut) {
      p = p.set('statut', filtres.statut);
    }
    if (filtres.annonceur) {
      p = p.set('annonceur', filtres.annonceur);
    }
    if (filtres.ville) {
      p = p.set('ville', filtres.ville);
    }
    return this.http.get<Campagne[]>('/api/campagnes', { params: p });
  }

  campagne(id: number): Observable<Campagne> {
    return this.http.get<Campagne>(`/api/campagnes/${id}`);
  }

  creer(demande: DemandeCampagne): Observable<Campagne> {
    return this.http.post<Campagne>('/api/campagnes', demande);
  }

  modifier(id: number, demande: DemandeCampagne): Observable<Campagne> {
    return this.http.put<Campagne>(`/api/campagnes/${id}`, demande);
  }

  supprimer(id: number): Observable<void> {
    return this.http.delete<void>(`/api/campagnes/${id}`);
  }

  televerserVisuel(id: number, fichier: File): Observable<Campagne> {
    const donnees = new FormData();
    donnees.append('fichier', fichier, fichier.name);
    return this.http.post<Campagne>(`/api/campagnes/${id}/visuel`, donnees);
  }

  /** Visuel lu avec le jeton (pas d'URL publique) puis affiché depuis une URL locale ; à libérer par l'appelant. */
  visuel(id: number): Observable<string> {
    return this.http.get(`/api/campagnes/${id}/visuel`, { responseType: 'blob' }).pipe(map((b) => URL.createObjectURL(b)));
  }

  verifier(id: number): Observable<ApercuCampagne> {
    return this.http.post<ApercuCampagne>(`/api/campagnes/${id}/verification`, {});
  }

  apercuCiblage(villes: string[], types: string[], porteurs: string[]): Observable<ApercuCampagne> {
    let p = new HttpParams();
    villes.forEach((v) => (p = p.append('villes', v)));
    types.forEach((t) => (p = p.append('types', t)));
    porteurs.forEach((c) => (p = p.append('porteurs', c)));
    return this.http.get<ApercuCampagne>('/api/campagnes/ecrans', { params: p });
  }

  valider(id: number): Observable<Campagne> {
    return this.http.post<Campagne>(`/api/campagnes/${id}/validation`, {});
  }

  suspendre(id: number): Observable<Campagne> {
    return this.http.post<Campagne>(`/api/campagnes/${id}/suspension`, {});
  }

  reprendre(id: number): Observable<Campagne> {
    return this.http.post<Campagne>(`/api/campagnes/${id}/reprise`, {});
  }

  repasserEnBrouillon(id: number): Observable<Campagne> {
    return this.http.post<Campagne>(`/api/campagnes/${id}/brouillon`, {});
  }

  prolonger(id: number, dateFin: string): Observable<Campagne> {
    return this.http.patch<Campagne>(`/api/campagnes/${id}/fin`, { dateFin });
  }

  resultats(id: number): Observable<ResultatsCampagne> {
    return this.http.get<ResultatsCampagne>(`/api/campagnes/${id}/resultats`);
  }

  /** Télécharge le rapport annonceur (PDF généré par le serveur) ; renvoie le nom du fichier enregistré. */
  telechargerRapport(id: number): Observable<string> {
    return this.http
      .get(`/api/campagnes/${id}/rapport`, { params: { format: 'pdf' }, responseType: 'blob', observe: 'response' })
      .pipe(map((reponse) => enregistrer(reponse, `rapport-annonceur-${id}.pdf`)));
  }
}

/**
 * Message affiché pour une erreur du service : le motif réel (champ « detail » des ProblemDetail) quand il existe, sinon un
 * texte par code HTTP. Le statut 0 n'est « injoignable » que lorsque le navigateur n'a reçu aucune réponse.
 */
export function messageErreurCampagne(e: unknown): string {
  if (e instanceof HttpErrorResponse) {
    const detail = (e.error as { detail?: string } | null)?.detail;
    switch (e.status) {
      case 0:
        return 'Aucune réponse du serveur (service arrêté, réseau coupé ou requête redirigée vers une mauvaise adresse) : réessayez dans un instant.';
      case 401:
        return detail ?? 'Votre session a expiré : reconnectez-vous.';
      case 403:
        return detail ?? "Vous n'avez pas le droit d'effectuer cette action.";
      case 404:
        return detail ?? 'Élément introuvable.';
      case 413:
        return 'Le fichier est trop volumineux pour le serveur (5 Mo au plus).';
      case 502:
      case 503:
      case 504:
        return detail ?? `Le service Campagnes est indisponible (erreur ${e.status}) : réessayez dans un instant.`;
      default:
        if (detail) {
          return detail;
        }
        return e.status >= 500 ? `Erreur du service Campagnes (${e.status}).` : `Requête refusée (${e.status}).`;
    }
  }
  return 'Une erreur est survenue : réessayez.';
}

/** Conflits renvoyés avec une erreur 409 de validation, reprise ou prolongation (liste vide sinon). */
export function conflitsDe(e: unknown): ConflitCampagne[] {
  if (e instanceof HttpErrorResponse && e.status === 409) {
    const conflits = (e.error as { conflits?: ConflitCampagne[] } | null)?.conflits;
    return Array.isArray(conflits) ? conflits : [];
  }
  return [];
}
