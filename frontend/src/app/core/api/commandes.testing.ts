import { signal } from '@angular/core';
import { Observable, of } from 'rxjs';
import { Commande, DemandeCommande } from '../modeles';

/** Doublure de CommandesService pour les tests : historique en mémoire, envois notés, sans HTTP ni WebSocket. */
export function commandesDeTest(envois: DemandeCommande[] = [], reponse?: () => Observable<Commande>) {
  return {
    parPorteur: signal<Record<string, Commande[]>>({}),
    demarrer: () => undefined,
    charger: () => undefined,
    envoyer: (d: DemandeCommande): Observable<Commande> => {
      envois.push(d);
      return reponse ? reponse() : of({
        id: 1, porteurCode: d.porteurCode, type: d.type, parametres: d.parametres, statut: 'ENVOYEE', auteur: 'test',
        creeLe: '2026-10-30T10:00:00Z', dateEnvoi: '2026-10-30T10:00:00Z', dateAccuse: null, dateFin: null, message: null,
      });
    },
  };
}
