import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import { Espace, FiltresRapport, RapportHebdomadaire } from '../modeles';
import { FormatExport, enregistrer, parametres } from './rapports.service';

/**
 * Espaces filiales (service Rapports) : un responsable reçoit toujours l'espace de sa filiale (le serveur ignore
 * « filiale ») ; ADMIN et DIRECTION choisissent la filiale.
 */
@Injectable({ providedIn: 'root' })
export class EspacesService {
  private readonly http = inject(HttpClient);

  espace(filtres: FiltresRapport, filiale: string | null = null): Observable<Espace> {
    return this.http.get<Espace>('/api/rapports/espace', { params: avecFiliale(parametres(filtres), filiale) });
  }

  /** Rapport de l'espace à la demande ; renvoie le nom du fichier enregistré. */
  exporter(format: FormatExport, filtres: FiltresRapport, filiale: string | null = null): Observable<string> {
    const params = avecFiliale(parametres(filtres), filiale).set('format', format);
    return this.http
      .get('/api/rapports/espace/export', { params, responseType: 'blob', observe: 'response' })
      .pipe(map((reponse) => enregistrer(reponse, `rapport.${format}`)));
  }

  hebdomadaires(filiale: string | null = null): Observable<RapportHebdomadaire[]> {
    return this.http.get<RapportHebdomadaire[]>('/api/rapports/hebdomadaires', { params: avecFiliale(new HttpParams(), filiale) });
  }

  telechargerHebdomadaire(id: number, format: FormatExport, filiale: string | null = null): Observable<string> {
    const params = avecFiliale(new HttpParams(), filiale).set('format', format);
    return this.http
      .get(`/api/rapports/hebdomadaires/${id}`, { params, responseType: 'blob', observe: 'response' })
      .pipe(map((reponse) => enregistrer(reponse, `rapport-hebdo.${format}`)));
  }
}

function avecFiliale(p: HttpParams, filiale: string | null): HttpParams {
  return filiale ? p.set('filiale', filiale) : p;
}
