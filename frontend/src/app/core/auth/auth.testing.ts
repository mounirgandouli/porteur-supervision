import { computed, signal } from '@angular/core';
import { AuthService } from './auth.service';
import { LIBELLES_ROLE, Role, permissions, rolePrincipal } from './permissions';

/** Doublure d'AuthService pour les tests : un utilisateur connecté avec les rôles donnés, sans Keycloak. */
export function authDeTest(roles: Role[], filiale: string | null = null): Partial<AuthService> {
  const utilisateur = signal({ id: 'id-test', login: 'test', nom: 'Utilisateur de test', roles, filiale });
  return {
    utilisateur,
    permissions: computed(() => permissions(utilisateur().roles, utilisateur().filiale)),
    libelleRole: computed(() => LIBELLES_ROLE[rolePrincipal(roles) ?? 'TECHNICIEN']),
    jetonValide: () => Promise.resolve('jeton-de-test'),
    deconnecter: () => undefined,
  };
}
