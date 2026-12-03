import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { from, switchMap } from 'rxjs';
import { AuthService } from '../auth/auth.service';

/** Ajoute le jeton Keycloak aux appels de l'API (tous passent par la gateway, sous /api). */
export const jetonInterceptor: HttpInterceptorFn = (requete, suivant) => {
  if (!requete.url.startsWith('/api/')) {
    return suivant(requete);
  }
  const auth = inject(AuthService);
  return from(auth.jetonValide()).pipe(
    switchMap((jeton) => suivant(requete.clone({ setHeaders: { Authorization: `Bearer ${jeton}` } }))),
  );
};
