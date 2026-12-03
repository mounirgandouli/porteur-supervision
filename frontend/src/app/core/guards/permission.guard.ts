import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { Permissions, pageAccueil } from '../auth/permissions';

/**
 * Page d'accueil : un technicien arrive sur « Mes interventions », un responsable de filiale sur son espace,
 * la Direction sur le tableau de bord ; la supervision reste accessible par /supervision à qui y a droit.
 */
export const accueilSelonRole: CanActivateFn = () => {
  const page = pageAccueil(inject(AuthService).permissions());
  return page ? inject(Router).createUrlTree([page]) : true;
};

/** Page réservée : sans la permission, retour à la page d'accueil du profil (le serveur refuserait de toute façon). */
export function exigerPermission(permission: keyof Permissions): CanActivateFn {
  return () => {
    const p = inject(AuthService).permissions();
    return p[permission] || inject(Router).createUrlTree([pageAccueil(p) ?? '/']);
  };
}
