import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams, HttpResponse } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import { FiltresRapport, Indicateurs } from '../modeles';

export type FormatExport = 'pdf' | 'xlsx';

/**
 * Accès au service Rapports (BF10) via la gateway : indicateurs du tableau de bord et exports PDF / Excel générés par
 * le serveur (le périmètre d'un responsable de filiale y est appliqué).
 */
@Injectable({ providedIn: 'root' })
export class RapportsService {
  private readonly http = inject(HttpClient);

  indicateurs(filtres: FiltresRapport): Observable<Indicateurs> {
    return this.http.get<Indicateurs>('/api/rapports/indicateurs', { params: parametres(filtres) });
  }

  /** Télécharge le rapport (le jeton est ajouté par l'intercepteur) ; renvoie le nom du fichier enregistré. */
  exporter(format: FormatExport, filtres: FiltresRapport): Observable<string> {
    return this.http
      .get('/api/rapports/export', { params: parametres(filtres).set('format', format), responseType: 'blob', observe: 'response' })
      .pipe(map((reponse) => enregistrer(reponse, `rapport.${format}`)));
  }
}

export function parametres(f: FiltresRapport): HttpParams {
  let p = new HttpParams().set('periode', f.periode);
  if (f.periode === 'PERSONNALISEE') {
    p = p.set('debut', f.debut ?? '').set('fin', f.fin ?? '');
  }
  if (f.ville) {
    p = p.set('ville', f.ville);
  }
  if (f.type) {
    p = p.set('type', f.type);
  }
  return p;
}

/** Nom tiré de l'en-tête Content-Disposition, puis enregistrement par le navigateur. */
export function enregistrer(reponse: HttpResponse<Blob>, parDefaut: string): string {
  const entete = reponse.headers.get('Content-Disposition') ?? '';
  const nom = /filename="?([^";]+)"?/.exec(entete)?.[1] ?? parDefaut;
  const url = URL.createObjectURL(reponse.body!);
  const lien = document.createElement('a');
  lien.href = url;
  lien.download = nom;
  lien.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
  return nom;
}
